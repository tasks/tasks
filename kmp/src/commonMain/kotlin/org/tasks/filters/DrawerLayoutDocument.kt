package org.tasks.filters

import co.touchlab.kermit.Logger
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.tasks.data.NO_ORDER

/**
 * The drawer layout of one sync account as it is synced between devices: its list groups, which
 * list is in which group, the shared order of groups and lists without a group, and the order of
 * the lists (the "Customize drawer" order, also the order inside a group).
 *
 * Lists are keyed by their server identity (the collection uid, [org.tasks.data.entity.CaldavCalendar.url]),
 * never by local uuids, so that a new install can map the layout once its lists arrived. Entries
 * for lists that are not (yet) on a device are kept, not pruned.
 */
@Serializable
data class DrawerLayoutDocument(
    val v: Int = VERSION,
    val groups: List<LayoutGroup> = emptyList(),
    /** collection uid -> group id */
    val lists: Map<String, String> = emptyMap(),
    /** The shared block order: `g:<group id>` and `l:<collection uid>` (lists without a group). Null without groups. */
    val order: List<String>? = null,
    /** Collection uids in the account's list order. Null: no custom order (sorted by name). */
    val listOrder: List<String>? = null,
    val mtime: Long = 0,
) {
    val isEmpty: Boolean get() = normalized().let { it.groups.isEmpty() && it.listOrder == null }

    /** Same layout, whatever the mtime and the cleanup [normalized] does. */
    fun sameLayout(other: DrawerLayoutDocument?): Boolean =
        other != null && normalized().copy(mtime = 0) == other.normalized().copy(mtime = 0)

    /**
     * Cleaned: each group once, list entries only for groups that exist, the block order only with
     * groups, with each valid key once and the groups missing from it at the end.
     */
    fun normalized(): DrawerLayoutDocument {
        val groups = groups.filter { it.id.isNotBlank() }.distinctBy { it.id }
        val ids = groups.mapTo(HashSet()) { it.id }
        val lists = lists.filter { (uid, group) -> uid.isNotBlank() && group in ids }
        val order = if (groups.isEmpty()) null else {
            val valid = order.orEmpty().filter { key ->
                AccountListGroups.groupOfKey(key)?.let { it in ids }
                    ?: AccountListGroups.listOfKey(key)?.let { it.isNotBlank() && it !in lists }
                    ?: false
            }.distinct()
            valid + groups.map { AccountListGroups.groupKey(it.id) }.filter { it !in valid }
        }
        val listOrder = listOrder?.filter { it.isNotBlank() }?.distinct()?.ifEmpty { null }
        // The groups in the order they are shown (the group picker shows them that way too).
        val position = order.orEmpty().withIndex().associate { (i, key) -> key to i }
        val sorted = groups.sortedBy { position[AccountListGroups.groupKey(it.id)] ?: Int.MAX_VALUE }
        return copy(groups = sorted, lists = lists, order = order, listOrder = listOrder)
    }

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        const val VERSION = 1

        /**
         * Whether the folded state of a group syncs too. Off: it is view state, kept per device.
         * The only switch for it.
         */
        const val SYNC_COLLAPSED = false

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

        /** The remote content, decoded. */
        fun decode(content: String?): Decoded {
            if (content.isNullOrBlank()) return Decoded.Unreadable
            return try {
                val version = json.parseToJsonElement(content).jsonObject["v"]?.jsonPrimitive?.intOrNull
                    ?: return Decoded.Unreadable
                if (version > VERSION) {
                    Decoded.Newer(version)
                } else {
                    Decoded.Ok(json.decodeFromString(serializer(), content).normalized())
                }
            } catch (e: Exception) {
                Logger.e(e) { "Unreadable drawer layout" }
                Decoded.Unreadable
            }
        }
    }

    sealed interface Decoded {
        data class Ok(val document: DrawerLayoutDocument) : Decoded
        /** Written by a newer version of the app: left alone. */
        data class Newer(val version: Int) : Decoded
        data object Unreadable : Decoded
    }
}

@Serializable
data class LayoutGroup(
    val id: String,
    val name: String,
    /** Only with [DrawerLayoutDocument.SYNC_COLLAPSED]. */
    val collapsed: Boolean? = null,
)

/** A list of the account on this device. [uid] is its collection uid (calendar url). */
data class LayoutCalendar(
    val uuid: String,
    val uid: String,
    val order: Int = NO_ORDER,
    val name: String = "",
)

/** What this device has of an account's drawer layout. */
data class LocalLayout(
    val groups: AccountListGroups,
    val calendars: List<LayoutCalendar>,
    /** From a backup, lists not here yet: collection uid (url) -> group id. */
    val pending: Map<String, String> = emptyMap(),
)

/** The account's lists in their usual drawer order ([FilterProvider]: custom order first, then by name). */
internal fun List<LayoutCalendar>.inDrawerOrder(): List<LayoutCalendar> {
    val byName = AlphanumComparator<LayoutCalendar> { it.name }
    return if (all { it.order == NO_ORDER }) {
        sortedWith(byName.thenBy { it.uid })
    } else {
        sortedWith(
            compareBy<LayoutCalendar> { if (it.order == NO_ORDER) 1 else 0 }
                .thenBy { if (it.order == NO_ORDER) 0 else it.order }
                .then(byName)
                .thenBy { it.uid }
        )
    }
}

/**
 * [local] with the keys of [base] that [keep] accepts and [local] lacks put back where they were in
 * [base]: each after the key before it in [base] (or first).
 */
internal fun interleave(local: List<String>, base: List<String>?, keep: (String) -> Boolean): List<String> {
    if (base.isNullOrEmpty()) return local
    val result = local.toMutableList()
    val present = result.toHashSet()
    var position = 0
    base.forEach { key ->
        val index = if (key in present) result.indexOf(key) else -1
        if (index >= 0) {
            position = index + 1
        } else if (keep(key)) {
            result.add(position, key)
            present.add(key)
            position++
        }
    }
    return result
}

/**
 * This device's layout as a document. [base] is the document of the last sync, [known] the
 * collection uids that were on this device then (null: never synced, or restored from a backup:
 * everything here counts as this device's own choice).
 *
 * Lists that are not here and were not here at the last sync keep their entries from [base] (and
 * from the backup's [LocalLayout.pending]); lists that arrived since then take theirs from there
 * too, as this device had no say about them yet. Lists that were here and are gone are dropped.
 */
fun LocalLayout.toDocument(base: DrawerLayoutDocument?, known: Set<String>?): DrawerLayoutDocument {
    val present = calendars.filter { it.uid.isNotBlank() }.associateBy { it.uid }
    val uidOf = calendars.filter { it.uid.isNotBlank() }.associate { it.uuid to it.uid }
    val arrivals = if (known == null) emptySet() else present.keys - known
    val gone = if (known == null) emptySet() else known - present.keys
    fun fromBase(uid: String) = (uid !in present && uid !in gone) || uid in arrivals
    val value = groups.inManualOrder()
    val layoutGroups = value.groups.map {
        LayoutGroup(it.id, it.name, if (DrawerLayoutDocument.SYNC_COLLAPSED) it.collapsed else null)
    }
    val groupIds = layoutGroups.mapTo(HashSet()) { it.id }
    val lists = LinkedHashMap<String, String>()
    base?.lists?.forEach { (uid, group) -> if (fromBase(uid)) lists[uid] = group }
    val stored = value.lists.mapNotNull { (uuid, group) -> uidOf[uuid]?.let { it to group } }.toMap()
    pending.forEach { (uid, group) ->
        if ((uid !in present || uid in arrivals || uid !in stored) && uid !in gone) lists[uid] = group
    }
    stored.forEach { (uid, group) -> if (uid !in arrivals) lists[uid] = group }
    val ordered = calendars.filter { it.uid.isNotBlank() }.inDrawerOrder()
    val order = if (layoutGroups.isEmpty()) null else {
        val complete = value.withCompleteOrder(ordered.map { it.uuid })
        val local = complete.order.orEmpty().mapNotNull { key ->
            if (AccountListGroups.groupOfKey(key) != null) return@mapNotNull key
            AccountListGroups.listOfKey(key)
                ?.let { uidOf[it] }
                ?.takeIf { it !in arrivals }
                ?.let { AccountListGroups.listKey(it) }
        }
        interleave(local, base?.order) { key -> AccountListGroups.listOfKey(key)?.let(::fromBase) ?: false }
    }
    val custom = ordered.filter { it.order != NO_ORDER && it.uid !in arrivals }.map { it.uid }
    val listOrder = interleave(custom, base?.listOrder, ::fromBase).ifEmpty { null }
    return DrawerLayoutDocument(
        groups = layoutGroups,
        lists = lists.filterValues { it in groupIds },
        order = order,
        listOrder = listOrder,
    ).normalized()
}

/** What applying a document changes on this device. */
data class AppliedLayout(
    val groups: AccountListGroups,
    /** calendar uuid -> new order, only for lists whose order changes */
    val orders: Map<String, Int>,
)

/**
 * [document] for this device's lists. Folded state stays as it is here ([idMap]: group ids of
 * this device that became another id, see [mergeLayouts]); new groups start unfolded.
 */
fun LocalLayout.apply(document: DrawerLayoutDocument, idMap: Map<String, String> = emptyMap()): AppliedLayout {
    val doc = document.normalized()
    val present = calendars.filter { it.uid.isNotBlank() }.associateBy { it.uid }
    val uuidOf = present.mapValues { it.value.uuid }
    val collapsed = groups.groups.associate { (idMap[it.id] ?: it.id) to it.collapsed }
    val newGroups = doc.groups.map { group ->
        ListGroup(
            id = group.id,
            name = group.name,
            collapsed = group.collapsed?.takeIf { DrawerLayoutDocument.SYNC_COLLAPSED }
                ?: collapsed[group.id]
                ?: false,
        )
    }
    val lists = doc.lists.mapNotNull { (uid, group) -> uuidOf[uid]?.let { it to group } }.toMap()
    val positions = doc.listOrder.orEmpty().filter { it in present }.withIndex().associate { (i, uid) -> uid to i }
    val newOrders = present.values.associate { it.uuid to (positions[it.uid] ?: NO_ORDER) }
    val reordered = calendars.map { it.copy(order = newOrders[it.uuid] ?: it.order) }.inDrawerOrder()
    val value = AccountListGroups(
        groups = newGroups,
        lists = lists,
        ordered = true,
        order = doc.order?.mapNotNull { key ->
            if (AccountListGroups.groupOfKey(key) != null) key
            else AccountListGroups.listOfKey(key)?.let { uuidOf[it] }?.let { AccountListGroups.listKey(it) }
        },
    ).withCompleteOrder(reordered.map { it.uuid })
    return AppliedLayout(
        groups = value,
        orders = calendars.filter { newOrders[it.uuid] != null && newOrders[it.uuid] != it.order }
            .associate { it.uuid to newOrders.getValue(it.uuid) },
    )
}

data class MergedLayout(
    val document: DrawerLayoutDocument,
    /** Group ids of this device that the merge gave the id of the same group on the server. */
    val idMap: Map<String, String> = emptyMap(),
)

/**
 * Three-way merge of this device's [local] layout and the server's [remote] one, both changed
 * from [base] (the last synced document; null: never synced). Per key: what one side changed
 * wins; changed on both sides, this device wins. Groups: added on either side stay, deleted on
 * either side go, a rename on this device wins. Orders: this device's order, without what the
 * server removed, then what only the server added. Never synced: a group here with the same name
 * as one on the server is that group.
 */
fun mergeLayouts(base: DrawerLayoutDocument?, local: DrawerLayoutDocument, remote: DrawerLayoutDocument?): MergedLayout {
    if (remote == null) return MergedLayout(local.normalized())
    val r = remote.normalized()
    var idMap = emptyMap<String, String>()
    var l = local.normalized()
    if (base == null) {
        val remoteIds = r.groups.mapTo(HashSet()) { it.id }
        val byName = r.groups.associateBy { it.name.trim().lowercase() }
        idMap = l.groups
            .filter { it.id !in remoteIds }
            .mapNotNull { group -> byName[group.name.trim().lowercase()]?.let { group.id to it.id } }
            .toMap()
        if (idMap.isNotEmpty()) l = l.withGroupIds(idMap)
    }
    val b = (base ?: DrawerLayoutDocument()).normalized()
    val baseGroups = b.groups.associateBy { it.id }
    val localGroups = l.groups.associateBy { it.id }
    val remoteGroups = r.groups.associateBy { it.id }
    val groups = (l.groups.map { it.id } + r.groups.map { it.id }).distinct().mapNotNull { id ->
        val was = baseGroups[id]
        val mine = localGroups[id]
        val theirs = remoteGroups[id]
        when {
            // never synced (a group found by name): the server's name
            mine != null && theirs != null ->
                if (was == null || mine.name == was.name) theirs.copy(collapsed = mine.collapsed) else mine
            mine != null -> mine.takeIf { was == null }
            theirs != null -> theirs.takeIf { was == null }
            else -> null
        }
    }
    val lists = (l.lists.keys + r.lists.keys + b.lists.keys).mapNotNull { uid ->
        val mine = l.lists[uid]
        val group = if (mine == b.lists[uid]) r.lists[uid] else mine
        group?.let { uid to it }
    }.toMap()
    val merged = DrawerLayoutDocument(
        groups = groups,
        lists = lists,
        order = mergeKeys(b.order, l.order, r.order),
        listOrder = mergeKeys(b.listOrder, l.listOrder, r.listOrder),
    ).normalized()
    return MergedLayout(document = merged, idMap = idMap)
}

internal fun mergeKeys(base: List<String>?, local: List<String>?, remote: List<String>?): List<String>? {
    if (local == base) return remote
    if (remote == base) return local
    if (local == null) return null
    if (remote == null) return local
    val was = base.orEmpty().toSet()
    val removedThere = was - remote.toSet()
    val removedHere = was - local.toSet()
    val kept = local.filter { it !in removedThere }
    val keptSet = kept.toHashSet()
    return kept + remote.filter { it !in keptSet && it !in removedHere }
}

private fun DrawerLayoutDocument.withGroupIds(map: Map<String, String>): DrawerLayoutDocument {
    fun id(value: String) = map[value] ?: value
    return copy(
        groups = groups.map { it.copy(id = id(it.id)) }.distinctBy { it.id },
        lists = lists.mapValues { id(it.value) },
        order = order?.map { key ->
            AccountListGroups.groupOfKey(key)?.let { AccountListGroups.groupKey(id(it)) } ?: key
        },
    ).normalized()
}
