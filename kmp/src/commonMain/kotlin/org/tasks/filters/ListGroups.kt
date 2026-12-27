package org.tasks.filters

import androidx.datastore.preferences.core.stringPreferencesKey
import co.touchlab.kermit.Logger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.tasks.data.UUIDHelper
import org.tasks.preferences.TasksPreferences

/**
 * Named groups of lists inside one account in the drawer. Kept in the app preferences, one entry
 * per account, never in the database. EteSync accounts also sync them ([DrawerLayoutSync]).
 */
@Serializable
data class ListGroup(
    val id: String,
    val name: String,
    val collapsed: Boolean = false,
)

@Serializable
data class AccountListGroups(
    /** In the order the user gave them; the drawer shows them in this order. */
    val groups: List<ListGroup> = emptyList(),
    /** calendar uuid -> group id */
    val lists: Map<String, String> = emptyMap(),
    /**
     * False for values stored before groups had a manual order: those were shown sorted by name,
     * so [ListGroupStore] sorts them by name once when reading them.
     */
    val ordered: Boolean = false,
    /**
     * One shared order of the account's drawer "blocks": [groupKey] for a group (with its lists),
     * [listKey] for a list without a group. Null (values stored before there was a shared order):
     * the groups first, in their order, then the lists without a group in their usual order.
     * Groups and ungrouped lists missing from it come after it, in that same way.
     */
    val order: List<String>? = null,
    /**
     * The groups were deleted on purpose (by hand on this device, or by the server's layout): no
     * groups here then means "none", not "not read". See [DrawerLayoutSync].
     */
    val cleared: Boolean = false,
) {
    fun groupOf(calendarUuid: String?): ListGroup? =
        lists[calendarUuid]?.let { id -> groups.find { it.id == id } }

    /** Without list entries whose list or group no longer exists. */
    fun pruned(calendarUuids: Set<String>): AccountListGroups {
        val groupIds = groups.mapTo(HashSet()) { it.id }
        val kept = copy(lists = lists.filter { (calendar, group) -> calendar in calendarUuids && group in groupIds })
        return kept.copy(
            order = if (groups.isEmpty()) null else order?.filter { key ->
                listOfKey(key)?.let { it in calendarUuids } ?: true
            }?.let { kept.copy(order = it).blocks() }
        )
    }

    val isEmpty: Boolean get() = groups.isEmpty() && lists.isEmpty() && order == null

    /**
     * The stored shared order, cleaned: only groups that exist and lists that have no group, each
     * once, plus the groups missing from it at the end. Ungrouped lists missing from it are not in
     * here (the store does not know them); [blockOrder] adds them.
     */
    fun blocks(): List<String> {
        val groupIds = groups.mapTo(HashSet()) { it.id }
        val base = order.orEmpty()
            .filter { key ->
                groupOfKey(key)?.let { it in groupIds }
                    ?: listOfKey(key)?.let { groupOf(it) == null }
                    ?: false
            }
            .distinct()
        return base + groups.map { groupKey(it.id) }.filter { it !in base }
    }

    /**
     * The full shared order, given the account's lists without a group in their usual drawer order
     * ([ungrouped], calendar uuids): [blocks], then the ungrouped lists not in it, in that order.
     */
    fun blockOrder(ungrouped: List<String>): List<String> {
        val blocks = blocks()
        val known = blocks.toHashSet()
        return blocks + ungrouped.map { listKey(it) }.filter { it !in known }
    }

    /**
     * With the shared order filled in from [calendars] (all the account's lists, in their usual
     * drawer order). No groups: no shared order, so the drawer is as without groups.
     */
    fun withCompleteOrder(calendars: List<String>): AccountListGroups =
        if (groups.isEmpty()) {
            copy(order = null)
        } else {
            copy(order = blockOrder(calendars.filter { groupOf(it) == null }))
        }

    /** An old value (sorted by name in the drawer) turned into the same manual order. */
    fun inManualOrder(): AccountListGroups =
        if (ordered) this else copy(groups = groups.sortedWith(GROUP_ORDER), ordered = true)

    /** Group [groupId] moved [offset] blocks (-1 up, +1 down); unchanged at the ends. */
    fun moved(groupId: String, offset: Int): AccountListGroups = movedBlock(groupKey(groupId), offset)

    /** Ungrouped list [calendarUuid] moved [offset] blocks (-1 up, +1 down); unchanged at the ends. */
    fun movedList(calendarUuid: String, offset: Int): AccountListGroups =
        if (groups.isEmpty() || groupOf(calendarUuid) != null) this else movedBlock(listKey(calendarUuid), offset)

    private fun movedBlock(key: String, offset: Int): AccountListGroups {
        val blocks = blocks().let { if (key in it || listOfKey(key) == null) it else it + key }
        val from = blocks.indexOf(key)
        val to = from + offset
        if (from < 0 || to !in blocks.indices) return this
        return withBlockOrder(blocks.toMutableList().apply { add(to, removeAt(from)) })
    }

    /**
     * With [order] as the shared order (e.g. from drag and drop in Customize drawer). Groups not in
     * it keep their place after it ([blocks]). No groups: unchanged.
     */
    fun withBlockOrder(order: List<String>): AccountListGroups {
        if (groups.isEmpty()) return this
        // Keep the groups array in the same order, so the group picker shows them that way too.
        val position = order.withIndex().associate { (index, k) -> k to index }
        return copy(
            order = order,
            groups = groups.sortedBy { position[groupKey(it.id)] ?: Int.MAX_VALUE },
        ).let { it.copy(order = it.blocks()) }
    }

    /** Whether ungrouped list [calendarUuid] can move up / down among the blocks. */
    fun canMoveList(calendarUuid: String): Pair<Boolean, Boolean> {
        if (groups.isEmpty() || groupOf(calendarUuid) != null) return false to false
        val blocks = blocks()
        val index = blocks.indexOf(listKey(calendarUuid))
        // Not in the stored order yet: it is shown after it, at the end.
        return if (index < 0) blocks.isNotEmpty() to false else (index > 0) to (index < blocks.lastIndex)
    }

    companion object {
        private const val GROUP_KEY = "g:"
        private const val LIST_KEY = "l:"

        fun groupKey(groupId: String) = GROUP_KEY + groupId
        fun listKey(calendarUuid: String) = LIST_KEY + calendarUuid
        fun groupOfKey(key: String): String? = key.takeIf { it.startsWith(GROUP_KEY) }?.removePrefix(GROUP_KEY)
        fun listOfKey(key: String): String? = key.takeIf { it.startsWith(LIST_KEY) }?.removePrefix(LIST_KEY)
    }
}

/** A group row in the drawer, between an account header and the account's lists. */
data class ListGroupHeader(
    val accountUuid: String,
    val group: ListGroup,
    val children: List<Filter>,
    val isFirst: Boolean = false,
    val isLast: Boolean = false,
) : FilterListItem {
    override val itemType = FilterListItem.Type.SUBHEADER

    override fun areItemsTheSame(other: FilterListItem): Boolean =
        other is ListGroupHeader && accountUuid == other.accountUuid && group.id == other.group.id
}

/**
 * The account's lists (already in drawer order) with the groups put in, in the shared block order
 * ([AccountListGroups.blockOrder]): each group followed by its lists unless collapsed, and the
 * lists without a group at their own place. Entries for lists or groups that no longer exist are
 * ignored. No groups: the lists unchanged.
 */
fun List<Filter>.withListGroups(
    accountUuid: String,
    groups: AccountListGroups,
): List<FilterListItem> {
    if (groups.groups.isEmpty()) return this
    val byGroup = groupBy { (it as? CaldavFilter)?.let { f -> groups.groupOf(f.calendar.uuid)?.id } }
    val value = groups.inManualOrder()
    val ungrouped = byGroup[null].orEmpty()
    val byUuid = ungrouped
        .filterIsInstance<CaldavFilter>()
        .filter { it.calendar.uuid != null }
        .associateBy { it.calendar.uuid!! }
    val groupsById = value.groups.associateBy { it.id }
    val blocks = value.blockOrder(byUuid.keys.toList())
    return buildList {
        blocks.forEachIndexed { index, key ->
            AccountListGroups.groupOfKey(key)?.let { groupsById[it] }?.let { group ->
                val children = byGroup[group.id].orEmpty()
                add(
                    ListGroupHeader(
                        accountUuid = accountUuid,
                        group = group,
                        children = children,
                        isFirst = index == 0,
                        isLast = index == blocks.lastIndex,
                    )
                )
                if (!group.collapsed) addAll(children)
            }
            AccountListGroups.listOfKey(key)?.let { byUuid[it] }?.let { add(it) }
        }
        // Anything that is not a list with a uuid keeps its place at the end, as before.
        addAll(ungrouped.filter { it !in byUuid.values })
    }
}

/** Without group [groupId]; its lists take its place in the shared order, in [listOrder] first. */
internal fun AccountListGroups.withoutGroup(groupId: String, listOrder: List<String>): AccountListGroups {
    val members = lists.filterValues { it == groupId }.keys
    val position = listOrder.withIndex().associate { (index, uuid) -> uuid to index }
    val freed = members.sortedWith(compareBy<String> { position[it] ?: Int.MAX_VALUE }.thenBy { it })
    val blocks = blocks().toMutableList()
    val index = blocks.indexOf(AccountListGroups.groupKey(groupId))
    if (index >= 0) {
        blocks.removeAt(index)
        blocks.addAll(index, freed.map { AccountListGroups.listKey(it) })
    }
    val remaining = groups.filterNot { it.id == groupId }
    return copy(
        groups = remaining,
        lists = lists.filterValues { it != groupId },
        order = if (remaining.isEmpty()) null else blocks,
    )
}

private val GROUP_ORDER: Comparator<ListGroup> =
    AlphanumComparator<ListGroup> { it.name }.thenBy { it.id }

/**
 * What the [ListGroupStore]s of one [TasksPreferences] noted in this app session (not stored):
 * shared by all of them, as the drawer, the layout sync and the settings each have their own.
 */
class ListGroupSession {
    /** Accounts whose groups were read or written: true if there were groups. */
    internal val seen = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    /** account, or account/calendar uuid -> when [ListGroupStore.prune] first found it missing. */
    internal val missingSince = MutableStateFlow<Map<String, Long>>(emptyMap())
}

class ListGroupStore(
    private val preferences: TasksPreferences,
    private val now: () -> Long = { org.tasks.time.DateTimeUtils2.currentTimeMillis() },
) {
    private val seen get() = preferences.listGroupSession.seen
    private val missingSince get() = preferences.listGroupSession.missingSince

    private fun hadGroups(accountUuid: String) = seen.value[accountUuid] == true

    private fun remember(accountUuid: String, value: AccountListGroups) {
        val has = value.groups.isNotEmpty()
        if (seen.value[accountUuid] != has) seen.update { it + (accountUuid to has) }
    }

    /**
     * The account's groups. If they read as none while this app saw some before (and they were
     * not deleted meanwhile), that is logged with the reason and read again (a read of the preferences
     * file during a write could give no preferences at all).
     */
    suspend fun get(accountUuid: String): AccountListGroups {
        repeat(REREADS) { attempt ->
            val raw = preferences.get(key(accountUuid), "")
            val value = decode(raw)
            if (value.groups.isNotEmpty() || value.cleared || !hadGroups(accountUuid)) {
                remember(accountUuid, value)
                return value
            }
            val reason = when {
                raw.isNotBlank() -> "the stored value is unreadable"
                else -> preferences.snapshot().keyCount().let { keys ->
                    if (keys == 0) "the preferences read as empty (no keys at all)" else "the key is missing ($keys other keys)"
                }
            }
            Logger.w(tag = TAG) {
                "List groups of $accountUuid read as none, but there were groups before: $reason" +
                    if (attempt < REREADS - 1) "; reading again" else "; showing none"
            }
            if (attempt < REREADS - 1) delay(REREAD_DELAY_MS)
        }
        return AccountListGroups()
    }

    fun flow(accountUuid: String): Flow<AccountListGroups> =
        preferences.flow(key(accountUuid), "").map { decode(it) }

    fun changes(): Flow<Map<String, String>> = preferences.stringsByPrefix(PREFIX)

    /** A new group with [calendarUuid] in it, if given. */
    suspend fun createGroup(accountUuid: String, name: String, calendarUuid: String? = null): ListGroup {
        val group = ListGroup(id = UUIDHelper.newUUID(), name = name.trim())
        update(accountUuid) { groups ->
            groups.copy(
                groups = groups.groups + group,
                lists = if (calendarUuid == null) groups.lists else groups.lists + (calendarUuid to group.id),
                // A new group goes at the end; a list put in it leaves the shared order.
                order = groups.order
                    ?.let { order -> if (calendarUuid == null) order else order - AccountListGroups.listKey(calendarUuid) }
                    ?.plus(AccountListGroups.groupKey(group.id)),
            )
        }
        return group
    }

    suspend fun renameGroup(accountUuid: String, groupId: String, name: String) =
        update(accountUuid) { groups ->
            groups.copy(groups = groups.groups.map { if (it.id == groupId) it.copy(name = name.trim()) else it })
        }

    /**
     * The lists stay; they just have no group any more. They take the group's place in the shared
     * order, in [listOrder] (calendar uuids in their usual drawer order; others after those).
     */
    suspend fun deleteGroup(accountUuid: String, groupId: String, listOrder: List<String> = emptyList()) =
        update(accountUuid) { groups -> groups.withoutGroup(groupId, listOrder) }

    /** Move a group up ([offset] -1) or down (+1) in the account's shared order. */
    suspend fun moveGroup(accountUuid: String, groupId: String, offset: Int) =
        update(accountUuid) { it.moved(groupId, offset) }

    /** Move a list without a group up ([offset] -1) or down (+1) in the account's shared order. */
    suspend fun moveList(accountUuid: String, calendarUuid: String, offset: Int) =
        update(accountUuid) { it.movedList(calendarUuid, offset) }

    /** Store [order] as the account's shared order ([AccountListGroups.withBlockOrder]). */
    suspend fun setBlockOrder(accountUuid: String, order: List<String>) =
        update(accountUuid) { it.withBlockOrder(order) }

    /** Store a drag and drop result: membership and shared order of [layout] ([withLayout]). */
    suspend fun setLayout(accountUuid: String, layout: DrawerLayout) =
        update(accountUuid) { it.withLayout(layout) }

    suspend fun toggleCollapsed(accountUuid: String, groupId: String) =
        update(accountUuid) { groups ->
            groups.copy(groups = groups.groups.map { if (it.id == groupId) it.copy(collapsed = !it.collapsed) else it })
        }

    suspend fun setGroup(accountUuid: String, calendarUuid: String, groupId: String?) =
        update(accountUuid) { groups ->
            groups.copy(
                lists = if (groupId == null) groups.lists - calendarUuid else groups.lists + (calendarUuid to groupId),
                // Into a group: it leaves the shared order. Out of a group: it goes to the end.
                order = groups.order?.minus(AccountListGroups.listKey(calendarUuid)),
            )
        }

    /**
     * Lazy cleanup: forget accounts that are gone and lists that left an account, and fill in the
     * shared order ([AccountListGroups.withCompleteOrder]). [calendarsByAccount]: each account's
     * calendar uuids in their usual drawer order.
     */
    suspend fun prune(calendarsByAccount: Map<String, List<String>>) {
        val time = now()
        // An account or list that is missing for a moment keeps its entries: they are
        // only dropped once it has been missing for [MISSING_GRACE_MS] in this app session.
        val stale = preferences.stringsByPrefixNow(PREFIX).keys
            .map { it.removePrefix(PREFIX) }
            .filter { it !in calendarsByAccount }
            .filter { goneFor(it, time) }
        stale.forEach { account ->
            Logger.i(tag = TAG) { "Forgetting the list groups of account $account, missing since ${missingSince.value[account]}" }
            preferences.updateString(key(account)) { "" }
        }
        preferences.stringsByPrefixNow(PENDING_PREFIX).keys
            .map { it.removePrefix(PENDING_PREFIX) }
            .filter { it !in calendarsByAccount }
            .filter { goneFor(it, time) }
            .forEach { account -> preferences.updateString(pendingKey(account)) { "" } }
        calendarsByAccount.keys.forEach { present(it) }
        calendarsByAccount.forEach { (account, calendars) ->
            val current = get(account)
            val set = calendars.toSet()
            val referenced = current.lists.keys + current.order.orEmpty().mapNotNull { AccountListGroups.listOfKey(it) }
            set.forEach { present("$account/$it") }
            val keep = set + referenced.filter { it !in set && !goneFor("$account/$it", time) }
            if (current.pruned(keep).withCompleteOrder(calendars) != current) {
                update(account) { it.pruned(keep).withCompleteOrder(calendars) }
            }
        }
    }

    /** Whether [key] (an account, or account/list) has been missing for long enough; notes it as missing. */
    private fun goneFor(key: String, time: Long): Boolean {
        val since = missingSince.updateAndGet { if (key in it) it else it + (key to time) }.getValue(key)
        return time - since >= MISSING_GRACE_MS
    }

    private fun present(key: String) {
        if (key in missingSince.value) missingSince.update { it - key }
    }

    /** Every account's stored value, by account uuid. */
    suspend fun all(): Map<String, AccountListGroups> =
        preferences.stringsByPrefixNow(PREFIX)
            .mapKeys { (key, _) -> key.removePrefix(PREFIX) }
            .mapValues { (_, value) -> decode(value) }
            .filterValues { !it.isEmpty }

    /** List entries from a backup whose list did not exist yet: list url -> group id. */
    suspend fun pending(accountUuid: String): Map<String, String> =
        decodePending(preferences.get(pendingKey(accountUuid), ""))

    internal suspend fun updatePending(accountUuid: String, block: (Map<String, String>) -> Map<String, String>) {
        preferences.updateString(pendingKey(accountUuid)) { encodePending(block(decodePending(it ?: ""))) }
    }

    /**
     * Put waiting lists from a backup into their group once a list with that url is in the
     * account ([calendarUrls]: account uuid -> calendar uuid -> url). A list that already has a
     * group keeps it; entries whose group is gone are dropped.
     */
    suspend fun applyPending(calendarUrls: Map<String, Map<String, String?>>) {
        calendarUrls.forEach { (account, calendars) ->
            val pending = pending(account)
            if (pending.isEmpty()) return@forEach
            val byUrl = calendars.entries
                .filter { !it.value.isNullOrBlank() }
                .associate { (uuid, url) -> url!! to uuid }
            val groups = get(account)
            val groupIds = groups.groups.mapTo(HashSet()) { it.id }
            val done = pending.filter { (url, group) -> group !in groupIds || url in byUrl }
            if (done.isEmpty()) return@forEach
            update(account) { current ->
                current.copy(
                    lists = current.lists + done
                        .filter { (url, group) -> group in groupIds && url in byUrl }
                        .map { (url, group) -> byUrl.getValue(url) to group }
                        .filter { (calendar, _) -> calendar !in current.lists }
                )
            }
            updatePending(account) { it - done.keys }
        }
    }

    /**
     * Read-modify-write of the stored value. An unreadable stored value is left as it is, never
     * replaced by a change made to "no groups". Groups that go to none here are marked
     * [AccountListGroups.cleared] (on purpose, e.g. the last group deleted by hand).
     */
    internal suspend fun update(accountUuid: String, block: (AccountListGroups) -> AccountListGroups) {
        var written: AccountListGroups? = null
        preferences.updateString(key(accountUuid)) { raw ->
            val before = decodeOrNull(raw.orEmpty())
            if (before == null) {
                Logger.e(tag = TAG) { "List groups of $accountUuid are unreadable, not changing them" }
                return@updateString raw.orEmpty()
            }
            val changed = block(before)
            val after = when {
                changed.groups.isNotEmpty() -> changed.copy(cleared = false)
                before.groups.isNotEmpty() || before.cleared -> changed.copy(cleared = true)
                else -> changed
            }
            written = after
            encode(after)
        }
        written?.let { remember(accountUuid, it) }
    }

    companion object {
        private const val TAG = "ListGroupStore"
        private const val REREADS = 3
        private const val REREAD_DELAY_MS = 25L
        /** How long an account or list must be missing before [prune] forgets its entries. */
        const val MISSING_GRACE_MS = 10 * 60 * 1000L

        const val PREFIX = "drawer_list_groups_"
        /** Must not start with [PREFIX]. */
        const val PENDING_PREFIX = "pending_list_groups_"

        private val PENDING_SERIALIZER = MapSerializer(String.serializer(), String.serializer())

        private fun pendingKey(accountUuid: String) = stringPreferencesKey(PENDING_PREFIX + accountUuid)

        private fun decodePending(value: String): Map<String, String> =
            if (value.isBlank()) {
                emptyMap()
            } else {
                try {
                    json.decodeFromString(PENDING_SERIALIZER, value)
                } catch (e: Exception) {
                    Logger.e(e) { "Unreadable pending list groups, ignoring them" }
                    emptyMap()
                }
            }

        private fun encodePending(value: Map<String, String>): String =
            if (value.isEmpty()) "" else json.encodeToString(PENDING_SERIALIZER, value)

        private val json = Json { ignoreUnknownKeys = true }

        private fun key(accountUuid: String) = stringPreferencesKey(PREFIX + accountUuid)

        internal fun decode(value: String): AccountListGroups = decodeOrNull(value) ?: AccountListGroups()

        /** Null: [value] is not readable (logged). */
        private fun decodeOrNull(value: String): AccountListGroups? =
            if (value.isBlank()) {
                AccountListGroups()
            } else {
                try {
                    json.decodeFromString(AccountListGroups.serializer(), value).inManualOrder()
                } catch (e: Exception) {
                    Logger.e(e) { "Unreadable list groups, ignoring them" }
                    null
                }
            }

        internal fun encode(groups: AccountListGroups): String =
            if (groups.isEmpty && !groups.cleared) "" else json.encodeToString(AccountListGroups.serializer(), groups.copy(ordered = true))
    }
}
