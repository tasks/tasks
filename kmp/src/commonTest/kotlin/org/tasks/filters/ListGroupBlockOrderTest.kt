package org.tasks.filters

import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tasks.InMemoryDataStore
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.preferences.TasksPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** One shared order of groups and lists without a group, per account. */
class ListGroupBlockOrderTest {
    private val account = CaldavAccount(uuid = "acc")

    private fun list(uuid: String) =
        CaldavFilter(calendar = CaldavCalendar(uuid = uuid, name = uuid, account = "acc"), account = account)

    private val preferences = TasksPreferences(InMemoryDataStore())
    private var time = 0L
    private val store = ListGroupStore(preferences) { time }

    /** The account's lists in their usual drawer order (e.g. the Customize drawer order). */
    private var calendars = listOf("a", "b", "c", "d", "e")

    /** What the drawer build does: fill in / clean up the stored order. */
    private suspend fun build() = store.prune(mapOf("acc" to calendars))

    /** The drawer rows as text: "[Group]" for a group, the calendar uuid for a list (indented: "  x"). */
    private suspend fun drawer(): List<String> {
        build()
        var inGroup = emptySet<Filter>()
        return calendars.map { list(it) }.withListGroups("acc", store.get("acc")).map { item ->
            when (item) {
                is ListGroupHeader -> {
                    inGroup = item.children.toSet()
                    "[${item.group.name}]"
                }
                is CaldavFilter -> if (item in inGroup) "  ${item.calendar.uuid}" else item.calendar.uuid!!
                else -> error(item)
            }
        }
    }

    private suspend fun moveList(uuid: String, offset: Int) = store.moveList("acc", uuid, offset)

    @Test
    fun noGroupsNothingChanges() = runTest {
        val lists = calendars.map { list(it) }
        assertSame(lists, lists.withListGroups("acc", store.get("acc")))
        build()
        assertEquals(emptyMap(), preferences.stringsByPrefixNow(ListGroupStore.PREFIX).filterValues { it.isNotEmpty() })
        // no groups: nothing to move, nothing stored
        moveList("c", -1)
        assertEquals(calendars, drawer())
        assertNull(store.get("acc").order)
    }

    @Test
    fun valueFromBeforeTheSharedOrderShowsTheSame() = runTest {
        // as stored by REPORT18: ordered groups, no shared order
        preferences.updateString(stringPreferencesKey(ListGroupStore.PREFIX + "acc")) {
            """{"groups":[{"id":"w","name":"Work"},{"id":"h","name":"Home"}],"lists":{"b":"h","d":"w"},"ordered":true}"""
        }
        val before = calendars.map { list(it) }.withListGroups("acc", store.get("acc"))
            .map { (it as? ListGroupHeader)?.group?.name ?: (it as CaldavFilter).calendar.uuid }
        assertEquals(listOf("Work", "d", "Home", "b", "a", "c", "e"), before)
        assertEquals(listOf("[Work]", "  d", "[Home]", "  b", "a", "c", "e"), drawer())
        // the build wrote the same order down
        assertEquals(listOf("g:w", "g:h", "l:a", "l:c", "l:e"), store.get("acc").order)
    }

    @Test
    fun ungroupedListAboveTheFirstGroupAndBetweenGroups() = runTest {
        store.createGroup("acc", "G1", "a")
        store.createGroup("acc", "G2", "b")
        assertEquals(listOf("[G1]", "  a", "[G2]", "  b", "c", "d", "e"), drawer())

        moveList("c", -1)
        assertEquals(listOf("[G1]", "  a", "c", "[G2]", "  b", "d", "e"), drawer())
        moveList("c", -1)
        assertEquals(listOf("c", "[G1]", "  a", "[G2]", "  b", "d", "e"), drawer())
        // at the top: up does nothing
        moveList("c", -1)
        assertEquals(listOf("c", "[G1]", "  a", "[G2]", "  b", "d", "e"), drawer())
        assertEquals(false to true, store.get("acc").canMoveList("c"))
        assertEquals(true to false, store.get("acc").canMoveList("e"))
        assertEquals(false to false, store.get("acc").canMoveList("a")) // in a group
        // at the bottom: down does nothing
        moveList("e", 1)
        assertEquals(listOf("c", "[G1]", "  a", "[G2]", "  b", "d", "e"), drawer())
        moveList("e", -1)
        assertEquals(listOf("c", "[G1]", "  a", "[G2]", "  b", "e", "d"), drawer())
    }

    @Test
    fun groupMovesAmongAllBlocksAndKnowsTheEnds() = runTest {
        val g1 = store.createGroup("acc", "G1", "a")
        val g2 = store.createGroup("acc", "G2", "b")
        drawer()
        store.moveGroup("acc", g2.id, 1)
        assertEquals(listOf("[G1]", "  a", "c", "[G2]", "  b", "d", "e"), drawer())
        store.moveGroup("acc", g1.id, 1)
        store.moveGroup("acc", g1.id, -1)
        store.moveGroup("acc", g1.id, -1) // already at the top
        assertEquals(listOf("[G1]", "  a", "c", "[G2]", "  b", "d", "e"), drawer())
        repeat(5) { store.moveGroup("acc", g1.id, 1) }
        assertEquals(listOf("c", "[G2]", "  b", "d", "e", "[G1]", "  a"), drawer())
        // the group picker follows the same order
        assertEquals(listOf("G2", "G1"), store.get("acc").groups.map { it.name })

        val headers = calendars.map { list(it) }.withListGroups("acc", store.get("acc")).filterIsInstance<ListGroupHeader>()
        assertEquals(listOf(false, false), headers.map { it.isFirst })
        assertEquals(listOf(false, true), headers.map { it.isLast })
    }

    @Test
    fun deletingAGroupPutsItsListsWhereTheGroupWas() = runTest {
        store.createGroup("acc", "G1", "a")
        val g2 = store.createGroup("acc", "G2", "d")
        store.setGroup("acc", "b", g2.id)
        store.createGroup("acc", "G3", "e")
        moveList("c", -1) // c between G2 and G3
        assertEquals(listOf("[G1]", "  a", "[G2]", "  b", "  d", "c", "[G3]", "  e"), drawer())

        // lists in their usual order (b before d), as the drawer passes them
        store.deleteGroup("acc", g2.id, listOf("b", "d"))
        assertEquals(listOf("[G1]", "  a", "b", "d", "c", "[G3]", "  e"), drawer())
    }

    @Test
    fun deletingTheLastGroupGivesTheUsualOrderBack() = runTest {
        val g = store.createGroup("acc", "G", "a")
        moveList("e", -1)
        drawer()
        store.deleteGroup("acc", g.id, listOf("a"))
        assertNull(store.get("acc").order)
        assertEquals(calendars, drawer())
    }

    @Test
    fun listIntoAndOutOfAGroup() = runTest {
        val g1 = store.createGroup("acc", "G1", "a")
        store.createGroup("acc", "G2", "b")
        moveList("c", -1)
        moveList("c", -1)
        assertEquals(listOf("c", "[G1]", "  a", "[G2]", "  b", "d", "e"), drawer())

        // into a group: leaves the shared order
        store.setGroup("acc", "c", g1.id)
        assertEquals(listOf("[G1]", "  a", "  c", "[G2]", "  b", "d", "e"), drawer())
        assertEquals(listOf("g:${g1.id}", "g:${store.get("acc").groups[1].id}", "l:d", "l:e"), store.get("acc").order)

        // out of a group: goes to the end
        store.setGroup("acc", "a", null)
        assertEquals(listOf("[G1]", "  c", "[G2]", "  b", "d", "e", "a"), drawer())

        // into a new group made from the list settings: the group goes to the end
        store.createGroup("acc", "G3", "d")
        assertEquals(listOf("[G1]", "  c", "[G2]", "  b", "e", "a", "[G3]", "  d"), drawer())
    }

    @Test
    fun newListGoesToTheEnd() = runTest {
        store.createGroup("acc", "G", "c")
        drawer()
        moveList("e", -1)
        moveList("e", -1)
        moveList("e", -1)
        assertEquals(listOf("[G]", "  c", "e", "a", "b", "d"), drawer())
        // "0" sorts first in the usual order, but it is new to the shared order
        calendars = listOf("0") + calendars
        assertEquals(listOf("[G]", "  c", "e", "a", "b", "d", "0"), drawer())
        // a list that is gone leaves the order, once it was gone for a while
        calendars = calendars - "b"
        assertEquals(listOf("[G]", "  c", "e", "a", "d", "0"), drawer())
        assertEquals(listOf("g:${store.get("acc").groups[0].id}", "l:e", "l:a", "l:b", "l:d", "l:0"), store.get("acc").order)
        time += ListGroupStore.MISSING_GRACE_MS
        assertEquals(listOf("[G]", "  c", "e", "a", "d", "0"), drawer())
        assertEquals(listOf("g:${store.get("acc").groups[0].id}", "l:e", "l:a", "l:d", "l:0"), store.get("acc").order)
    }

    @Test
    fun customizeDrawerOrderStillAppliesInsideGroups() = runTest {
        val g = store.createGroup("acc", "G", "a")
        store.setGroup("acc", "b", g.id)
        assertEquals(listOf("[G]", "  a", "  b", "c", "d", "e"), drawer())
        calendars = listOf("b", "a", "e", "d", "c")
        // inside the group: the new usual order; ungrouped lists keep their place in the shared order
        assertEquals(listOf("[G]", "  b", "  a", "c", "d", "e"), drawer())
    }

    @Test
    fun movingAListNotYetInTheOrder() {
        val value = AccountListGroups(groups = listOf(ListGroup("g", "G")), ordered = true)
        assertEquals(true to false, value.canMoveList("x"))
        assertEquals(listOf("l:x", "g:g"), value.movedList("x", -1).order)
        assertSame(value, value.movedList("x", 1))
    }

    // backup

    private val calendarRows = listOf(
        CaldavCalendar(uuid = "a", account = "acc", url = "col-a"),
        CaldavCalendar(uuid = "b", account = "acc", url = "col-b"),
        CaldavCalendar(uuid = "c", account = "acc", url = "col-c"),
        CaldavCalendar(uuid = "d", account = "acc", url = "col-d"),
        CaldavCalendar(uuid = "e", account = "acc", url = "col-e"),
    )

    private fun roundTrip(backup: List<ListGroupsBackup>): List<ListGroupsBackup> =
        decodeListGroupsBackup(Json.encodeToString(ListSerializer(ListGroupsBackup.serializer()), backup))

    /** New install: other account and list uuids, lists found by url. */
    private suspend fun ListGroupStore.importInto(backup: List<ListGroupsBackup>) =
        importBackup(
            backup,
            resolveAccount = { if (it == "acc") "new" else null },
            resolveCalendar = { _, _, url -> url?.removePrefix("col-")?.let { "new-$it" } },
        )

    private suspend fun newDrawer(other: ListGroupStore): List<String> {
        val uuids = calendars.map { "new-$it" }
        other.prune(mapOf("new" to uuids))
        val newAccount = CaldavAccount(uuid = "new")
        var inGroup = emptySet<Filter>()
        return uuids
            .map { CaldavFilter(calendar = CaldavCalendar(uuid = it, name = it, account = "new"), account = newAccount) }
            .withListGroups("new", other.get("new"))
            .map { item ->
                when (item) {
                    is ListGroupHeader -> "[${item.group.name}]".also { inGroup = item.children.toSet() }
                    is CaldavFilter -> item.calendar.uuid!!.removePrefix("new-").let { if (item in inGroup) "  $it" else it }
                    else -> error(item)
                }
            }
    }

    @Test
    fun backupRoundTripKeepsTheSharedOrder() = runTest {
        store.createGroup("acc", "G1", "a")
        store.createGroup("acc", "G2", "b")
        drawer()
        moveList("c", -1)
        moveList("c", -1)
        moveList("e", -1)
        val shown = drawer()
        assertEquals(listOf("c", "[G1]", "  a", "[G2]", "  b", "e", "d"), shown)

        val backup = roundTrip(store.exportBackup(calendarRows))
        assertEquals(listOf("col-c", null, null, "col-e", "col-d"), backup.single().order.map { it.url })

        val other = ListGroupStore(TasksPreferences(InMemoryDataStore()))
        other.importInto(backup)
        assertEquals(shown, newDrawer(other))
        // importing it again changes nothing
        val before = other.get("new")
        other.importInto(backup)
        assertEquals(before, other.get("new"))
    }

    @Test
    fun importMergeKeepsTheDeviceOrderAndAppendsBackupOnlyBlocks() = runTest {
        store.createGroup("acc", "Shared", "a")
        store.createGroup("acc", "OnlyInBackup", "b")
        drawer()
        moveList("c", -1)
        moveList("c", -1) // c, Shared, OnlyInBackup, d, e
        val backup = roundTrip(store.exportBackup(calendarRows))

        val other = ListGroupStore(TasksPreferences(InMemoryDataStore()))
        other.createGroup("new", "Shared", "new-d")
        newDrawer(other)
        repeat(4) { other.moveList("new", "new-e", -1) } // device: e, Shared(d), a, b, c
        assertEquals(listOf("e", "[Shared]", "  d", "a", "b", "c"), newDrawer(other))

        other.importInto(backup)
        // The device's order stays; the backup's new group goes after it. a and b had no group on
        // the device, so they join their backup group (and so leave the shared order).
        assertEquals(listOf("e", "[Shared]", "  a", "  d", "c", "[OnlyInBackup]", "  b"), newDrawer(other))
    }

    @Test
    fun oldBackupWithoutOrderStillImports() = runTest {
        // a REPORT18 backup: no "order"
        val old = """[{"account":"acc","groups":[{"id":"g1","name":"G1"},{"id":"g2","name":"G2"}],
            "lists":[{"calendar":"a","url":"col-a","group":"g1"},{"calendar":"b","url":"col-b","group":"g2"}]}]"""
        val other = ListGroupStore(TasksPreferences(InMemoryDataStore()))
        other.importInto(decodeListGroupsBackup(old))
        assertNull(other.get("new").order)
        assertEquals(listOf("[G1]", "  a", "[G2]", "  b", "c", "d", "e"), newDrawer(other))
    }
}
