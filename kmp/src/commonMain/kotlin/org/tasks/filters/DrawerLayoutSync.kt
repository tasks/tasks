package org.tasks.filters

import androidx.datastore.preferences.core.stringPreferencesKey
import co.touchlab.kermit.Logger
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_ETEBASE
import org.tasks.preferences.TasksPreferences
import kotlin.coroutines.cancellation.CancellationException

/** Where an account's drawer layout document is kept on the server. */
interface LayoutRemote {
    /**
     * The server's document. With [stoken] (from the last fetch) the answer may be [Fetch.Unchanged];
     * without it, it is always [Fetch.Missing] or [Fetch.Found].
     */
    suspend fun fetch(stoken: String?): Fetch

    /** Stores [content] as a new document (the first of the account). Returns its location. */
    suspend fun create(content: String): String

    /** Replaces [found] with [content], only if it did not change meanwhile (else [LayoutConflict]). */
    suspend fun update(found: Fetch.Found, content: String)

    sealed interface Fetch {
        data class Unchanged(val stoken: String?) : Fetch
        data class Missing(val stoken: String?) : Fetch
        /** [content] null: the place is there, without a document. */
        data class Found(val collection: String, val content: String?, val stoken: String?) : Fetch
    }
}

class LayoutConflict(cause: Throwable? = null) : Exception("drawer layout changed on the server", cause)

/** What the last sync of an account's layout left, kept on this device. */
@Serializable
data class LayoutSyncState(
    val collection: String? = null,
    val stoken: String? = null,
    /** The last synced document. */
    val base: DrawerLayoutDocument? = null,
    /** Collection uids that were on this device at the last sync. */
    val known: List<String>? = null,
    /** Restored from a backup since: this device's layout counts as changed, all of it. */
    val restored: Boolean = false,
)

/**
 * Syncs the drawer layout of an account ([DrawerLayoutDocument]) with a [LayoutRemote]. Nothing is
 * created on the server for an account without groups and without a custom list order. Never
 * throws (other than for cancellation): the layout never fails the sync of an account.
 */
class DrawerLayoutSync(
    private val preferences: TasksPreferences,
    private val caldavDao: CaldavDao,
    private val now: () -> Long = { org.tasks.time.DateTimeUtils2.currentTimeMillis() },
) {
    private val store = ListGroupStore(preferences)

    suspend fun isEnabled(): Boolean = preferences.get(TasksPreferences.syncListGroups, true)

    /** Returns whether this device's layout changed. */
    suspend fun sync(accountUuid: String, remote: LayoutRemote): Boolean =
        try {
            if (isEnabled()) synchronize(accountUuid, remote) else false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e, tag = TAG) { "Drawer layout not synchronized for $accountUuid" }
            false
        }

    private suspend fun synchronize(accountUuid: String, remote: LayoutRemote): Boolean {
        var changedHere = false
        repeat(2) { attempt ->
            val state = state(accountUuid)
            val local = readLocal(accountUuid)
            val known = if (state.base == null || state.restored) null else state.known?.toSet()
            val lost = lostGroups(accountUuid, state, local)
            // Groups that read as none without having been deleted are not "all deleted here":
            // this device takes the server's layout again (fetched in full) and uploads nothing.
            val mine = if (lost) state.base!! else local.toDocument(state.base, known)
            val present = local.calendars.map { it.uid }.filter { it.isNotBlank() }.toSet()
            val changed = !lost && (state.restored ||
                if (state.base == null) !mine.isEmpty else !mine.sameLayout(state.base))
            val fetch = remote.fetch(if (changed || lost || attempt > 0) null else state.stoken)
            val theirs: DrawerLayoutDocument? = when (fetch) {
                is LayoutRemote.Fetch.Unchanged -> {
                    if (!changed) {
                        // Lists that arrived or left: this device follows the document.
                        if (known != null && known != present) {
                            changedHere = applyHere(accountUuid, local, state.base ?: return changedHere, emptyMap()) || changedHere
                            saveState(accountUuid, state.copy(known = present.sorted()))
                        }
                        return changedHere
                    }
                    state.base
                }
                is LayoutRemote.Fetch.Missing -> null
                is LayoutRemote.Fetch.Found -> when (val decoded = DrawerLayoutDocument.decode(fetch.content)) {
                    is DrawerLayoutDocument.Decoded.Ok -> decoded.document
                    is DrawerLayoutDocument.Decoded.Newer -> {
                        Logger.w(tag = TAG) { "Drawer layout v${decoded.version} is newer than this app, left alone" }
                        return changedHere
                    }
                    DrawerLayoutDocument.Decoded.Unreadable -> {
                        if (fetch.content != null) Logger.w(tag = TAG) { "Unreadable drawer layout, replacing it" }
                        null
                    }
                }
            }
            if (fetch is LayoutRemote.Fetch.Missing && mine.isEmpty) {
                // Nothing to share and nothing shared: no collection.
                saveState(accountUuid, LayoutSyncState(stoken = fetch.stoken, known = present.sorted()))
                return changedHere
            }
            // Another place than last time (two devices created one at once): no common base.
            val samePlace = fetch !is LayoutRemote.Fetch.Found || state.collection == null || state.collection == fetch.collection
            val base = if (samePlace) state.base else null
            val merged = mergeLayouts(base, if (samePlace || lost) mine else local.toDocument(null, null), theirs)
            val document = merged.document
            // also when only lists arrived or left: they follow the document (writes only what differs)
            changedHere = applyHere(accountUuid, local, document, merged.idMap) || changedHere
            val stoken = when (fetch) {
                is LayoutRemote.Fetch.Unchanged -> fetch.stoken
                is LayoutRemote.Fetch.Missing -> fetch.stoken
                is LayoutRemote.Fetch.Found -> fetch.stoken
            }
            var collection = (fetch as? LayoutRemote.Fetch.Found)?.collection ?: state.collection
            if (!document.sameLayout(theirs) && !(theirs == null && document.isEmpty)) {
                val content = document.copy(mtime = now()).encode()
                try {
                    when (fetch) {
                        is LayoutRemote.Fetch.Found -> remote.update(fetch, content)
                        else -> collection = remote.create(content)
                    }
                } catch (e: LayoutConflict) {
                    Logger.i(tag = TAG) { "Drawer layout changed on the server meanwhile (attempt ${attempt + 1})" }
                    // This device has the merge now; the server does not: it is uploaded next time.
                    saveState(accountUuid, state.copy(base = theirs ?: state.base, stoken = null, known = present.sorted(), restored = state.restored))
                    return@repeat
                }
            }
            saveState(
                accountUuid,
                LayoutSyncState(collection = collection, stoken = stoken, base = document, known = present.sorted()),
            )
            return changedHere
        }
        return changedHere
    }

    private suspend fun applyHere(
        accountUuid: String,
        local: LocalLayout,
        document: DrawerLayoutDocument,
        idMap: Map<String, String>,
    ): Boolean {
        val applied = local.apply(document, idMap)
        var changed = false
        if (ListGroupStore.encode(applied.groups.copy(cleared = false)) != ListGroupStore.encode(local.groups.copy(cleared = false))) {
            store.update(accountUuid) { applied.groups }
            changed = true
        }
        if (applied.orders.isNotEmpty()) {
            val ids = caldavDao.getCalendarsByAccount(accountUuid).associate { it.uuid to it.id }
            applied.orders.forEach { (uuid, order) -> ids[uuid]?.let { caldavDao.setOrder(it, order) } }
            changed = true
        }
        return changed
    }

    /**
     * The last sync had groups, and here there are none, without them having been deleted
     * ([AccountListGroups.cleared]): a store that could not be read, or was emptied by something
     * other than the user. Also after a restore from a backup that had no groups for the account.
     */
    private fun lostGroups(accountUuid: String, state: LayoutSyncState, local: LocalLayout): Boolean {
        val had = state.base?.normalized()?.groups?.size ?: 0
        if (had == 0 || local.groups.groups.isNotEmpty() || local.groups.cleared) return false
        Logger.w(tag = TAG) {
            "List groups of $accountUuid are gone here, but the last sync had $had and they were not deleted: " +
                "not uploading that, taking the server's layout"
        }
        return true
    }

    private suspend fun readLocal(accountUuid: String): LocalLayout =
        LocalLayout(
            groups = store.get(accountUuid),
            calendars = caldavDao.getCalendarsByAccount(accountUuid).mapNotNull { calendar ->
                val uuid = calendar.uuid ?: return@mapNotNull null
                val uid = calendar.url?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                LayoutCalendar(uuid = uuid, uid = uid, order = calendar.order, name = calendar.name.orEmpty())
            },
            pending = store.pending(accountUuid),
        )

    /** The accounts whose layout here differs from the last synced one (to sync them soon), with that layout. */
    suspend fun changedAccounts(): Map<String, DrawerLayoutDocument> {
        if (!isEnabled()) return emptyMap()
        return caldavDao.getAccounts(TYPE_ETEBASE).mapNotNull { it.uuid }.mapNotNull { account ->
            val state = state(account)
            val known = if (state.base == null || state.restored) null else state.known?.toSet()
            val local = readLocal(account)
            // Lost groups: a sync soon brings them back (and uploads nothing).
            if (lostGroups(account, state, local)) return@mapNotNull account to state.base!!
            val mine = local.toDocument(state.base, known)
            val changed = state.restored || if (state.base == null) !mine.isEmpty else !mine.sameLayout(state.base)
            if (changed) account to mine else null
        }.toMap()
    }

    /**
     * Emits when a layout here changed so that it differs from the synced one: any change of
     * groups, membership or order (drawer, list settings, Customize drawer, a restore).
     */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun localChanges(): Flow<Map<String, DrawerLayoutDocument>> =
        combine(
            preferences.stringsByPrefix(ListGroupStore.PREFIX),
            preferences.stringsByPrefix(ListGroupStore.PENDING_PREFIX),
            preferences.stringsByPrefix(STATE_PREFIX),
            caldavDao.subscribeToCalendars().map { calendars -> calendars.map { Triple(it.uuid, it.url, it.order) } }.distinctUntilChanged(),
            preferences.flow(TasksPreferences.syncListGroups, true),
        ) { _, _, _, _, _ -> Unit }
            .debounce(DEBOUNCE_MS)
            .mapLatest {
                try {
                    changedAccounts()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.e(e, tag = TAG) { "Could not check the drawer layout" }
                    emptyMap()
                }
            }
            .distinctUntilChanged()
            .filter { it.isNotEmpty() }

    private suspend fun state(accountUuid: String): LayoutSyncState = readState(preferences, accountUuid)

    private suspend fun saveState(accountUuid: String, state: LayoutSyncState) {
        preferences.updateString(key(accountUuid)) { json.encodeToString(LayoutSyncState.serializer(), state) }
    }

    companion object {
        private const val TAG = "DrawerLayoutSync"
        /** Must not start with [ListGroupStore.PREFIX]. */
        const val STATE_PREFIX = "drawer_layout_sync_"
        private const val DEBOUNCE_MS = 1500L
        private val json = Json { ignoreUnknownKeys = true }

        private fun key(accountUuid: String) = stringPreferencesKey(STATE_PREFIX + accountUuid)

        internal suspend fun readState(preferences: TasksPreferences, accountUuid: String): LayoutSyncState {
            val value = preferences.get(key(accountUuid), "")
            if (value.isBlank()) return LayoutSyncState()
            return try {
                json.decodeFromString(LayoutSyncState.serializer(), value)
            } catch (e: Exception) {
                Logger.e(e, tag = TAG) { "Unreadable drawer layout sync state" }
                LayoutSyncState()
            }
        }

        /** After a restore from a backup: the next sync takes this device's layout as changed. */
        suspend fun markRestored(preferences: TasksPreferences, accountUuid: String) {
            preferences.updateString(key(accountUuid)) { value ->
                val state = value?.takeIf { it.isNotBlank() }?.let {
                    try {
                        json.decodeFromString(LayoutSyncState.serializer(), it)
                    } catch (e: Exception) {
                        null
                    }
                } ?: LayoutSyncState()
                json.encodeToString(LayoutSyncState.serializer(), state.copy(restored = true))
            }
        }
    }
}
