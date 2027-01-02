package org.tasks.caldav.push

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import at.bitfire.dav4jvm.ktor.Response
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.tasks.caldav.CaldavClientProvider
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.jobs.SyncWork
import org.tasks.jobs.networkConstraints
import org.tasks.sync.SyncSource
import org.unifiedpush.android.connector.UnifiedPush
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DavPushManager @Inject internal constructor(
    @ApplicationContext private val context: Context,
    private val store: PushStore,
    private val dao: CaldavDao,
    private val clients: CaldavClientProvider,
) {
    private val queue = PushQueue(context)
    private val lock = Mutex()
    private val recent = RecentHints()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal fun dispatch(action: suspend DavPushManager.() -> Unit) {
        scope.launch { optionalPush { action() } }
    }

    internal fun setting(account: CaldavAccount) = store.data.map { rows ->
        rows.find { it.enabled && it.matches(account) }
    }.catch { emit(null) }

    internal suspend fun enable(account: CaldavAccount): Unit = lock.withLock {
        val home = account.url ?: return
        if (!account.isCaldavAccount || account.isTasksOrg || https(home) == null) return
        val id = account.uuid ?: return
        val previous = store.data.first().find { it.account == id }
        if (previous?.enabled == true && previous.matches(account)) return
        if (dao.getAccountByUuid(id)?.let { it.url == home && it.username == account.username } != true) return
        val state = Registration(id, home, account.username,
            retired = previous?.takeIf { it.matches(account) }?.retired.orEmpty())
        store.put(state)
        queue.enqueue(state.instance, sync = true)
    }

    internal suspend fun disable(account: CaldavAccount, deleting: Boolean = false, expected: String? = null) {
        val retired = lock.withLock {
            val state = store.data.first().find { it.account == account.uuid } ?: return
            if (expected != null && (!state.enabled || expected != state.instance)) return
            val off = state.replace(null).copy(enabled = false, targets = emptyList(), retryAt = 0)
            val retryCleanup = !deleting && state.matches(account) && off.retired.isNotEmpty()
            if (retryCleanup) store.put(off) else store.remove(state.instance)
            if (state.targets.isNotEmpty()) optionalPush { UnifiedPush.unregister(context, state.instance) }
            queue.cancelSync(state.instance)
            if (retryCleanup) queue.enqueue(state.instance, sync = false)
            off
        }
        // Account removal destroys credentials. Never keep a copy for later cleanup.
        if (deleting && retired.matches(account) && retired.retired.isNotEmpty()) {
            withTimeoutOrNull(3000) {
                clients.forAccount(account).use { client ->
                    retired.retired.forEach { client.httpClient.unsubscribe(it) }
                }
            }
        }
    }

    internal suspend fun discover(state: Registration, resources: List<Response>): Unit = lock.withLock {
        val current = store.get(state.instance)?.takeIf { it.enabled } ?: return
        val next = current.discover(resources.mapNotNull { it.pushTarget(current.home) })
        if (next != current) store.put(next)
        if (next.instance != current.instance) {
            // Removing the last connector instance also clears the selected distributor.
            val distributor = UnifiedPush.getSavedDistributor(context)
            UnifiedPush.unregister(context, current.instance)
            if (distributor != null && UnifiedPush.getSavedDistributor(context) == null) {
                UnifiedPush.saveDistributor(context, distributor)
            }
        }
        if (next.retired.isNotEmpty() || next.due(System.currentTimeMillis()).isNotEmpty()) {
            queue.enqueue(next.instance, sync = false)
        }
    }

    internal suspend fun endpoint(instance: String, endpoint: Endpoint): Unit = lock.withLock {
        val state = store.get(instance)?.takeIf { it.enabled && it.targets.isNotEmpty() } ?: return
        if (!endpoint.valid()) return
        store.put(state.replace(endpoint))
        queue.enqueue(instance, sync = false)
    }

    internal suspend fun unavailable(instance: String, removed: Boolean) {
        val state = store.get(instance) ?: return
        if (removed) {
            val account = dao.getAccountByUuid(state.account) ?: return
            disable(account, expected = instance)
        } else {
            lock.withLock {
                val current = store.get(instance)?.takeIf { it.enabled } ?: return
                store.put(current.failed(System.currentTimeMillis(), RegistrationFailure(503)))
                queue.enqueue(instance, sync = false)
            }
        }
    }

    internal suspend fun message(instance: String, bytes: ByteArray) {
        val message = parseHint(bytes) ?: return
        val topic = message.topic?.topic ?: return
        lock.withLock {
            val now = System.currentTimeMillis()
            val state = store.get(instance) ?: return
            if (!state.accepts(instance, topic, now)) return
            // Tokens are opaque hints. Only the DAV response can advance the local sync token.
            val token = message.contentUpdate?.syncToken?.token
            if (recent.duplicate(instance, topic, token, now)) return
            queue.enqueue(instance, sync = true)
            recent.record(instance, topic, token, now)
        }
    }

    suspend fun account(instance: String): CaldavAccount? {
        val state = store.get(instance)?.takeIf { it.enabled } ?: return null
        return dao.getAccountByUuid(state.account)?.takeIf(state::matches)
    }

    /** WorkManager retries failed operations. Callback state can change while HTTP is in flight. */
    suspend fun maintain(instance: String): Boolean {
        val state = store.get(instance) ?: return true
        val account = dao.getAccountByUuid(state.account)?.takeIf(state::matches) ?: return true
        val now = System.currentTimeMillis()
        if (state.retryAt > now) return false
        val failure = optionalPush {
            clients.forAccount(account).use { client ->
                Maintenance(state, now).run(client.httpClient)
            }
        } ?: return true
        lock.withLock {
            store.get(instance)?.let { store.put(it.failed(now, failure)) }
        }
        return false
    }

    private inner class Maintenance(private val state: Registration, private val now: Long) {
        private val instance = state.instance

        suspend fun run(client: HttpClient) {
            for (url in state.retired) {
                client.unsubscribe(url)
                lock.withLock {
                    val current = store.get(instance) ?: return
                    store.put(current.copy(retired = current.retired - url))
                }
            }
            when {
                !state.enabled -> lock.withLock { store.remove(instance) }
                state.targets.isEmpty() -> return
                state.endpoint == null -> register()
                else -> renew(client, state.endpoint)
            }
        }

        private suspend fun register(): Unit = lock.withLock {
            val latest = store.get(instance) ?: return
            if (!latest.enabled || latest.endpoint != null || latest.targets != state.targets) return
            if (UnifiedPush.getSavedDistributor(context) == null) return
            UnifiedPush.register(context, instance, vapid = state.targets.first().vapid)
        }

        private suspend fun renew(client: HttpClient, endpoint: Endpoint) {
            for (target in state.due(now)) {
                if (currentRegistration(target, endpoint) == null) return
                val lease = client.subscribe(target, endpoint, now)
                if (!retain(lease, endpoint)) client.unsubscribe(lease.location)
            }
            lock.withLock {
                store.get(instance)?.let { store.put(it.copy(retryAt = 0, failures = 0)) }
            }
        }

        private suspend fun currentRegistration(target: Target, endpoint: Endpoint) =
            store.get(instance)?.takeIf { it.enabled && it.endpoint == endpoint && target in it.targets }

        private suspend fun retain(lease: Lease, endpoint: Endpoint): Boolean {
            lock.withLock {
                val current = currentRegistration(lease.target, endpoint) ?: return false
                val previous = current.leases.find { it.target == lease.target }
                val retired = previous?.location?.takeUnless { it == lease.location }
                store.put(current.copy(
                    leases = current.leases.filterNot { it.target == lease.target } + lease,
                    retired = current.retired + listOfNotNull(retired),
                ))
                if (retired != null) queue.enqueue(instance, sync = false)
                return true
            }
        }
    }

    companion object {
        const val EXTRA_INSTANCE = "dav_push_instance"
    }
}

/** Optional push failures must not cancel task sync or account removal. */
internal suspend fun optionalPush(block: suspend () -> Unit): Exception? {
    val failure = runCatching { block() }.exceptionOrNull() ?: return null
    if (failure !is Exception || failure is CancellationException) throw failure
    Timber.w("WebDAV Push unavailable (%s)", failure.javaClass.simpleName)
    return failure
}

private class PushQueue(private val context: Context) {
    private val work get() = WorkManager.getInstance(context)

    private fun syncName(instance: String) = "dav-sync-$instance"

    fun cancelSync(instance: String) {
        work.cancelUniqueWork(syncName(instance))
    }

    // Called under the manager lock. Keep a fixed burst window and one follow-up behind a running pass.
    suspend fun enqueue(instance: String, sync: Boolean): Unit = withContext(Dispatchers.IO) {
        val name = if (sync) syncName(instance) else "dav-register-$instance"
        val jobs = work.getWorkInfosForUniqueWork(name).get()
        if (jobs.none { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }) {
            val request = OneTimeWorkRequest.Builder(if (sync) SyncWork::class.java else SubscriptionWork::class.java)
                .setConstraints(networkConstraints)
                .setInputData(workDataOf(
                    DavPushManager.EXTRA_INSTANCE to instance,
                    SyncWork.EXTRA_SOURCE to SyncSource.PUSH_NOTIFICATION.name,
                ))
                .setInitialDelay(if (sync) 2L else 0L, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            work.enqueueUniqueWork(name, ExistingWorkPolicy.APPEND_OR_REPLACE, request).result.get()
        }
    }
}
