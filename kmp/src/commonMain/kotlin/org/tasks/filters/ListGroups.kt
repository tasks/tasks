package org.tasks.filters

import androidx.datastore.preferences.core.stringPreferencesKey
import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.tasks.data.UUIDHelper
import org.tasks.preferences.TasksPreferences

/**
 * Named groups of lists inside one account in the drawer. Kept on this device only, in the app
 * preferences, one entry per account: never in the database, on the server or in sync.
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
) {
    fun groupOf(calendarUuid: String?): ListGroup? =
        lists[calendarUuid]?.let { id -> groups.find { it.id == id } }

    /** Without list entries whose list or group no longer exists. */
    fun pruned(calendarUuids: Set<String>): AccountListGroups {
        val groupIds = groups.mapTo(HashSet()) { it.id }
        return copy(lists = lists.filter { (calendar, group) -> calendar in calendarUuids && group in groupIds })
    }

    val isEmpty: Boolean get() = groups.isEmpty() && lists.isEmpty()

    /** An old value (sorted by name in the drawer) turned into the same manual order. */
    fun inManualOrder(): AccountListGroups =
        if (ordered) this else copy(groups = groups.sortedWith(GROUP_ORDER), ordered = true)

    /** [groupId] moved [offset] places (-1 up, +1 down); unchanged at the ends. */
    fun moved(groupId: String, offset: Int): AccountListGroups {
        val from = groups.indexOfFirst { it.id == groupId }
        val to = from + offset
        if (from < 0 || to !in groups.indices) return this
        return copy(groups = groups.toMutableList().apply { add(to, removeAt(from)) })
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
 * The account's lists (already in drawer order) with the groups put in: groups first, in their
 * manual order, each followed by its lists unless collapsed; then the lists without a group. Entries for
 * lists or groups that no longer exist are ignored.
 */
fun List<Filter>.withListGroups(
    accountUuid: String,
    groups: AccountListGroups,
): List<FilterListItem> {
    if (groups.groups.isEmpty()) return this
    val byGroup = groupBy { (it as? CaldavFilter)?.let { f -> groups.groupOf(f.calendar.uuid)?.id } }
    return buildList {
        val ordered = groups.inManualOrder().groups
        ordered
            .forEachIndexed { index, group ->
                val children = byGroup[group.id].orEmpty()
                add(
                    ListGroupHeader(
                        accountUuid = accountUuid,
                        group = group,
                        children = children,
                        isFirst = index == 0,
                        isLast = index == ordered.lastIndex,
                    )
                )
                if (!group.collapsed) addAll(children)
            }
        addAll(byGroup[null].orEmpty())
    }
}

private val GROUP_ORDER: Comparator<ListGroup> =
    AlphanumComparator<ListGroup> { it.name }.thenBy { it.id }

class ListGroupStore(private val preferences: TasksPreferences) {

    suspend fun get(accountUuid: String): AccountListGroups =
        decode(preferences.get(key(accountUuid), ""))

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
            )
        }
        return group
    }

    suspend fun renameGroup(accountUuid: String, groupId: String, name: String) =
        update(accountUuid) { groups ->
            groups.copy(groups = groups.groups.map { if (it.id == groupId) it.copy(name = name.trim()) else it })
        }

    /** The lists stay; they just have no group any more. */
    suspend fun deleteGroup(accountUuid: String, groupId: String) =
        update(accountUuid) { groups ->
            groups.copy(
                groups = groups.groups.filterNot { it.id == groupId },
                lists = groups.lists.filterValues { it != groupId },
            )
        }

    /** Move up ([offset] -1) or down (+1) in the account's manual order. */
    suspend fun moveGroup(accountUuid: String, groupId: String, offset: Int) =
        update(accountUuid) { it.moved(groupId, offset) }

    suspend fun toggleCollapsed(accountUuid: String, groupId: String) =
        update(accountUuid) { groups ->
            groups.copy(groups = groups.groups.map { if (it.id == groupId) it.copy(collapsed = !it.collapsed) else it })
        }

    suspend fun setGroup(accountUuid: String, calendarUuid: String, groupId: String?) =
        update(accountUuid) { groups ->
            groups.copy(
                lists = if (groupId == null) groups.lists - calendarUuid else groups.lists + (calendarUuid to groupId)
            )
        }

    /** Lazy cleanup: forget accounts that are gone and lists that left an account. */
    suspend fun prune(calendarsByAccount: Map<String, Set<String>>) {
        val stale = preferences.stringsByPrefixNow(PREFIX).keys
            .map { it.removePrefix(PREFIX) }
            .filter { it !in calendarsByAccount }
        stale.forEach { account -> preferences.updateString(key(account)) { "" } }
        preferences.stringsByPrefixNow(PENDING_PREFIX).keys
            .map { it.removePrefix(PENDING_PREFIX) }
            .filter { it !in calendarsByAccount }
            .forEach { account -> preferences.updateString(pendingKey(account)) { "" } }
        calendarsByAccount.forEach { (account, calendars) ->
            val current = get(account)
            if (current.pruned(calendars) != current) {
                update(account) { it.pruned(calendars) }
            }
        }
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

    internal suspend fun update(accountUuid: String, block: (AccountListGroups) -> AccountListGroups) {
        preferences.updateString(key(accountUuid)) { encode(block(decode(it ?: ""))) }
    }

    companion object {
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

        internal fun decode(value: String): AccountListGroups =
            if (value.isBlank()) {
                AccountListGroups()
            } else {
                try {
                    json.decodeFromString(AccountListGroups.serializer(), value).inManualOrder()
                } catch (e: Exception) {
                    Logger.e(e) { "Unreadable list groups, ignoring them" }
                    AccountListGroups()
                }
            }

        internal fun encode(groups: AccountListGroups): String =
            if (groups.isEmpty) "" else json.encodeToString(AccountListGroups.serializer(), groups.copy(ordered = true))
    }
}
