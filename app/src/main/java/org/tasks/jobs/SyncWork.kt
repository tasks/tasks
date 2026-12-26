package org.tasks.jobs

import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.Context
import android.net.ConnectivityManager
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.ConnectivityManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import dagger.Lazy
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.R
import org.tasks.TasksApplication
import org.tasks.analytics.Firebase
import org.tasks.billing.Inventory
import org.tasks.caldav.CaldavSynchronizer
import org.tasks.caldav.push.DavPushManager
import org.tasks.caldav.push.optionalPush
import org.tasks.data.OpenTaskDao
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_CALDAV
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_ETEBASE
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_MICROSOFT
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_TASKS
import org.tasks.etebase.EtebaseSynchronizer
import org.tasks.extensions.Context.hasNetworkConnectivity
import org.tasks.gtasks.AndroidGoogleTaskSynchronizer
import org.tasks.injection.BaseWorker
import org.tasks.notifications.NotificationManager
import org.tasks.opentasks.OpenTasksSynchronizer
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.sync.microsoft.MicrosoftSynchronizer
import org.tasks.sync.SyncSource
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import timber.log.Timber

@HiltWorker
class SyncWork @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted workerParams: WorkerParameters,
    firebase: Firebase,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val preferences: Preferences,
    private val caldavDao: CaldavDao,
    private val caldavSynchronizer: Lazy<CaldavSynchronizer>,
    private val davPush: Lazy<DavPushManager>,
    private val etebaseSynchronizer: Lazy<EtebaseSynchronizer>,
    private val googleTaskSynchronizer: Lazy<AndroidGoogleTaskSynchronizer>,
    private val openTasksSynchronizer: Lazy<OpenTasksSynchronizer>,
    private val microsoftSynchronizer: Lazy<MicrosoftSynchronizer>,
    private val openTaskDao: OpenTaskDao,
    private val inventory: Inventory,
    private val tasksPreferences: TasksPreferences,
) : BaseWorker(context, workerParams, firebase) {

    override suspend fun run(): Result {
        Timber.d("Starting...")

        val instance = inputData.getString(DavPushManager.EXTRA_INSTANCE)
        if (source == SyncSource.BACKGROUND || instance != null) {
            ContextCompat.getSystemService(context, ConnectivityManager::class.java)?.apply {
                if (restrictBackgroundStatus == ConnectivityManagerCompat.RESTRICT_BACKGROUND_STATUS_ENABLED) {
                    Timber.w("Background restrictions enabled, skipping sync")
                    return Result.failure()
                }
            }
        }

        val alreadySyncing = tasksPreferences.getAndSet(TasksPreferences.syncOngoing, true) ?: false
        if (alreadySyncing) {
            Timber.d("Sync ongoing, source=$source")
            tasksPreferences.upgradeOngoingSyncSource(source)
            refreshBroadcaster.broadcastRefresh()
            return Result.retry()
        }
        setSyncSource(source)
        Timber.d("Sync started, source=$source")
        refreshBroadcaster.broadcastRefresh()
        try {
            doSync(instance)
            if (instance == null) preferences.lastSync = currentTimeMillis()
        } catch (e: Exception) {
            firebase.reportException(e)
        } finally {
            tasksPreferences.set(TasksPreferences.syncOngoing, false)
            setSyncSource(SyncSource.NONE)
            refreshBroadcaster.broadcastRefresh()
        }
        return Result.success()
    }

    private val source: SyncSource
        get() = SyncSource.fromString(inputData.getString(EXTRA_SOURCE))

    override fun getForegroundInfo() = ForegroundInfo(
        -2,
        NotificationCompat.Builder(context, NotificationManager.NOTIFICATION_CHANNEL_MISCELLANEOUS)
            .setSound(null)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSmallIcon(R.drawable.ic_check_white_24dp)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.syncing_tasks))
            .build()
    )

    override val resultOnException: Result
        get() = Result.success()

    private suspend fun setSyncSource(source: SyncSource) =
        tasksPreferences.set(TasksPreferences.syncSource, source.name)

    private suspend fun hasTosAcceptance(): Boolean {
        if (!TasksApplication.IS_GOOGLE_PLAY && !inventory.queryTasksAccount()) {
            return true
        }
        val currentTosVersion = firebase.getTosVersion()
        val acceptedTosVersion = tasksPreferences.get(TasksPreferences.acceptedTosVersion, 0)
        return acceptedTosVersion >= currentTosVersion
    }

    private suspend fun doSync(instance: String?) {
        if (!inventory.queryTasksAccount() && !inventory.awaitVerification()) {
            Timber.e("Could not confirm subscription, syncing without pro")
        }
        val hasNetworkConnectivity = context.hasNetworkConnectivity()
        if (instance != null) {
            if (hasNetworkConnectivity && hasTosAcceptance()) {
                val account = davPush.get().account(instance) ?: return
                Thread.currentThread().contextClassLoader = context.classLoader
                syncCaldav(account, inventory.queryHasPro(), instance)
            }
            return
        }
        if (hasNetworkConnectivity && hasTosAcceptance()) {
            val hasPro = inventory.queryHasPro()
            googleTaskJobs().plus(caldavJobs(hasPro)).awaitAll()
        }
        if (openTaskDao.shouldSync()) {
            openTasksSynchronizer.get().sync(hasPro = inventory.queryHasPro())

            if (source == SyncSource.USER_INITIATED) {
                AccountManager
                    .get(context)
                    .accounts
                    .filter { OpenTaskDao.SUPPORTED_TYPES.contains(it.type) }
                    .forEach {
                        Timber.d("Requesting sync for $it")
                        ContentResolver.requestSync(
                            it,
                            openTaskDao.authority,
                            Bundle().apply {
                                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
                            }
                        )
                    }
            }
        }
    }

    private suspend fun googleTaskJobs(): List<Deferred<Unit>> = coroutineScope {
        getGoogleAccounts()
            .map { account ->
                async(Dispatchers.IO) {
                    googleTaskSynchronizer.get().sync(account)
                }
            }
    }

    private suspend fun caldavJobs(hasPro: Boolean): List<Deferred<Unit>> = coroutineScope {
        getCaldavAccounts().map {
            async(Dispatchers.IO) {
                Thread.currentThread().contextClassLoader = context.classLoader
                when (it.accountType) {
                    TYPE_ETEBASE -> etebaseSynchronizer.get().sync(it, hasPro)
                    TYPE_TASKS -> caldavSynchronizer.get().sync(it, hasPro)
                    TYPE_CALDAV -> syncCaldav(it, hasPro)
                    TYPE_MICROSOFT -> microsoftSynchronizer.get().sync(it)
                }
            }
        }
    }

    private suspend fun syncCaldav(account: CaldavAccount, hasPro: Boolean, instance: String? = null) {
        val manager = davPush.get()
        val state = manager.setting(account).first()
        if (instance != null && state?.instance != instance) return
        val resources = caldavSynchronizer.get().sync(account, hasPro, discoverPush = state != null)
        if (state != null && resources != null) optionalPush { manager.discover(state, resources) }
    }

    private suspend fun getGoogleAccounts() =
        caldavDao.getAccounts(CaldavAccount.TYPE_GOOGLE_TASKS)

    private suspend fun getCaldavAccounts() =
            caldavDao.getAccounts(TYPE_CALDAV, TYPE_TASKS, TYPE_ETEBASE, TYPE_MICROSOFT)

    companion object {
        const val EXTRA_SOURCE = "extra_source"
    }
}
