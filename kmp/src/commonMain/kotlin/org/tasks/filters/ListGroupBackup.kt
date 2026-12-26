package org.tasks.filters

import co.touchlab.kermit.Logger
import kotlinx.serialization.Serializable
import org.tasks.data.UUIDHelper
import org.tasks.data.entity.CaldavCalendar

/**
 * One account's list groups in the app's JSON backup ("listGroups" in "data"). Keyed so that it
 * still fits after a new install: [account] is the account uuid that the backup's own
 * caldavCalendars use to point at their account (the importer maps it to the local account the
 * same way it maps those calendars), and each list carries its calendar uuid and its server
 * identity (the collection url / uid the app stores; blank for local lists, which the backup
 * restores with their uuid).
 */
@Serializable
data class ListGroupsBackup(
    val account: String,
    val groups: List<ListGroup> = emptyList(),
    val lists: List<ListGroupBackupList> = emptyList(),
    /**
     * The shared drawer order of groups and lists without a group. Empty in older backups (groups
     * first, then the other lists, as those versions showed them).
     */
    val order: List<ListGroupBackupBlock> = emptyList(),
)

/** One block of the shared order: a [group] (backup group id), or a list without a group. */
@Serializable
data class ListGroupBackupBlock(
    val group: String? = null,
    val calendar: String? = null,
    val url: String? = null,
)

@Serializable
data class ListGroupBackupList(
    val calendar: String,
    val url: String? = null,
    val group: String,
)

data class ListGroupImportResult(
    var accounts: Int = 0,
    var lists: Int = 0,
    var pending: Int = 0,
    var dropped: Int = 0,
    /** Local uuids of the accounts that got groups. */
    val imported: MutableSet<String> = LinkedHashSet(),
)

/** Every account's groups, with each list's url from [calendars]; lists that are gone are left out. */
suspend fun ListGroupStore.exportBackup(calendars: List<CaldavCalendar>): List<ListGroupsBackup> {
    val byUuid = calendars.associateBy { it.uuid }
    return all()
        .toSortedMap()
        .map { (account, value) ->
            val groupIds = value.groups.mapTo(HashSet()) { it.id }
            ListGroupsBackup(
                account = account,
                groups = value.groups,
                lists = value.lists
                    .filter { (calendar, group) -> group in groupIds && byUuid[calendar]?.account == account }
                    .map { (calendar, group) ->
                        ListGroupBackupList(calendar = calendar, url = byUuid[calendar]?.url, group = group)
                    }
                    .sortedBy { it.calendar },
                order = if (value.order == null) emptyList() else value.blocks().mapNotNull { key ->
                    AccountListGroups.groupOfKey(key)?.let { return@mapNotNull ListGroupBackupBlock(group = it) }
                    AccountListGroups.listOfKey(key)
                        ?.takeIf { byUuid[it]?.account == account }
                        ?.let { ListGroupBackupBlock(calendar = it, url = byUuid[it]?.url) }
                },
            )
        }
        .filter { it.groups.isNotEmpty() }
}

/**
 * Merges groups from a backup into this device. Never throws for bad data in the backup.
 *
 * Merge rule, per account: groups already on this device stay as they are (name, order, folded
 * state, lists). A group from the backup with the same name (ignoring case) as one on the device is
 * the same group; other groups from the backup are added after the device's groups, in the backup's
 * order. A list from the backup goes into its group unless it is already in a group on this device.
 * Shared order: the device's order stays as it is; blocks from the backup that are not in it yet
 * (new groups, lists without a group) are added after it, in the backup's order. On a device that
 * has no groups yet, that is simply the backup's order.
 *
 * [resolveAccount] maps a backup account uuid to a local account uuid (null: not on this device).
 * [resolveCalendar] maps (local account uuid, backup calendar uuid, url) to a local calendar uuid in
 * that account, or null if the list is not there (yet). Lists not there yet but with a url wait in
 * the pending entries and are put in their group by [ListGroupStore.applyPending] once a list with
 * that url appears (e.g. after the first sync); without a url they are dropped.
 */
suspend fun ListGroupStore.importBackup(
    backup: List<ListGroupsBackup>,
    resolveAccount: suspend (String) -> String?,
    resolveCalendar: suspend (account: String, calendar: String, url: String?) -> String?,
): ListGroupImportResult {
    val result = ListGroupImportResult()
    backup.forEach { entry ->
        try {
            importAccount(entry, resolveAccount, resolveCalendar, result)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e) { "Skipping list groups for ${entry.account}" }
            result.dropped += entry.lists.size
        }
    }
    return result
}

private suspend fun ListGroupStore.importAccount(
    entry: ListGroupsBackup,
    resolveAccount: suspend (String) -> String?,
    resolveCalendar: suspend (account: String, calendar: String, url: String?) -> String?,
    result: ListGroupImportResult,
) {
    val groups = entry.groups.filter { it.id.isNotBlank() && it.name.isNotBlank() }.distinctBy { it.id }
    if (groups.isEmpty()) return
    val account = resolveAccount(entry.account) ?: run {
        result.dropped += entry.lists.size
        return
    }
    val current = get(account)
    // backup group id -> group id on this device
    val groupIds = HashMap<String, String>()
    val added = ArrayList<ListGroup>()
    val taken = current.groups.mapTo(HashSet()) { it.id }
    groups.forEach { group ->
        val name = group.name.trim()
        val same = (current.groups + added).firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
        if (same != null) {
            groupIds[group.id] = same.id
        } else {
            val id = if (group.id in taken) UUIDHelper.newUUID() else group.id
            taken.add(id)
            added.add(ListGroup(id = id, name = name, collapsed = group.collapsed))
            groupIds[group.id] = id
        }
    }
    val lists = HashMap<String, String>()
    val pending = HashMap<String, String>()
    entry.lists.forEach { list ->
        val group = groupIds[list.group] ?: run {
            result.dropped++
            return@forEach
        }
        val calendar = resolveCalendar(account, list.calendar, list.url)
        when {
            calendar != null -> lists[calendar] = group
            !list.url.isNullOrBlank() -> pending[list.url] = group
            else -> result.dropped++
        }
    }
    val order = entry.order.mapNotNull { block ->
        when {
            block.group != null -> groupIds[block.group]?.let { AccountListGroups.groupKey(it) }
            block.calendar != null ->
                resolveCalendar(account, block.calendar, block.url)?.let { AccountListGroups.listKey(it) }
            else -> null
        }
    }
    update(account) { now ->
        val known = now.groups.mapTo(HashSet()) { it.id }
        val newGroups = added.filter { it.id !in known }
        val allIds = known + newGroups.map { it.id }
        val merged = now.copy(
            groups = now.groups + newGroups,
            lists = now.lists + lists.filter { (calendar, group) -> calendar !in now.lists && group in allIds },
        )
        if (now.order == null && order.isEmpty()) {
            merged
        } else {
            // The device's order first (as shown now), then what only the backup has.
            val device = if (now.groups.isEmpty()) emptyList() else now.blocks()
            merged.copy(order = (device + order).distinct()).let { it.copy(order = it.blocks()) }
        }
    }
    result.lists += lists.keys.count { it !in current.lists }
    if (pending.isNotEmpty()) {
        updatePending(account) { now -> now + pending.filterKeys { it !in now } }
        result.pending += pending.size
    }
    result.accounts++
    result.imported.add(account)
}

private val backupJson = kotlinx.serialization.json.Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/** The "listGroups" value of a backup; unreadable entries (or an unreadable value) are skipped. */
fun decodeListGroupsBackup(value: String): List<ListGroupsBackup> {
    val array = try {
        backupJson.parseToJsonElement(value) as? kotlinx.serialization.json.JsonArray
    } catch (e: Exception) {
        Logger.e(e) { "Unreadable list groups in backup" }
        null
    } ?: return emptyList()
    return array.mapNotNull { element ->
        try {
            backupJson.decodeFromJsonElement(ListGroupsBackup.serializer(), element)
        } catch (e: Exception) {
            Logger.e(e) { "Skipping unreadable list groups entry in backup" }
            null
        }
    }
}
