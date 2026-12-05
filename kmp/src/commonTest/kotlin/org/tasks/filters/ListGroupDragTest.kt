package org.tasks.filters

import kotlinx.coroutines.test.runTest
import org.tasks.InMemoryDataStore
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.preferences.TasksPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Drag and drop of groups and lists in Customize drawer. */
class ListGroupDragTest {
    private val account = CaldavAccount(uuid = "acc")
    private val other = CaldavAccount(uuid = "other")

    private val preferences = TasksPreferences(InMemoryDataStore())
    private val store = ListGroupStore(preferences)

    /** The account's lists in their usual drawer order. */
    private var calendars = listOf("a", "b", "c", "d", "e")

    private fun list(uuid: String, account: CaldavAccount = this.account) =
        CaldavFilter(calendar = CaldavCalendar(uuid = uuid, name = uuid, account = account.uuid), account = account)

    /** The screen's rows: this account (groups unfolded) followed by an account without groups. */
    private suspend fun rows(): List<FilterListItem> {
        store.prune(mapOf("acc" to calendars))
        val groups = store.get("acc").let { it.copy(groups = it.groups.map { g -> g.copy(collapsed = false) }) }
        return calendars.map { list(it) }.withListGroups("acc", groups) + listOf(list("x", other), list("y", other))
    }

    private fun List<FilterListItem>.text(): List<String> = map { item ->
        when (item) {
            is ListGroupHeader -> "[${item.group.name}]"
            is CaldavFilter -> if (ListGroupDrag.groupOf(this, item) != null) "  ${item.calendar.uuid}" else item.calendar.uuid!!
            else -> error(item)
        }
    }

    private fun List<FilterListItem>.row(text: String) = this[text().indexOfFirst { it.trim().removeSurrounding("[", "]") == text }]

    /** Drag [source] over each of [targets] in turn, as ItemTouchHelper does, then "drop". */
    private suspend fun drag(source: String, vararg targets: String): List<FilterListItem> {
        var rows = rows()
        val dragged = rows.row(source)
        targets.forEach { rows = ListGroupDrag.move(rows, dragged, rows.row(it)) }
        // what the screen stores on drop
        store.setBlockOrder("acc", ListGroupDrag.blockOrder(rows, "acc"))
        calendars = ListGroupDrag.lists(rows, "acc").map { it.calendar.uuid!! }
        return rows
    }

    /** The drawer as built from what is stored. */
    private suspend fun drawer(): List<String> {
        store.prune(mapOf("acc" to calendars))
        var inGroup = emptySet<Filter>()
        return calendars.map { list(it) }.withListGroups("acc", store.get("acc")).map { item ->
            when (item) {
                is ListGroupHeader -> "[${item.group.name}]".also { inGroup = item.children.toSet() }
                is CaldavFilter -> if (item in inGroup) "  ${item.calendar.uuid}" else item.calendar.uuid!!
                else -> error(item)
            }
        }
    }

    private suspend fun setup() {
        val g1 = store.createGroup("acc", "G1", "a")
        store.setGroup("acc", "b", g1.id)
        store.createGroup("acc", "G2", "d")
    }

    @Test
    fun rowsShowGroupsWithTheirListsAndUngroupedBlocks() = runTest {
        setup()
        assertEquals(listOf("[G1]", "  a", "  b", "[G2]", "  d", "c", "e", "x", "y"), rows().text())
    }

    @Test
    fun dragAGroupBelowAnUngroupedListAndBack() = runTest {
        setup()
        // G2 down over c: the whole group goes after c
        val down = drag("G2", "c")
        assertEquals(listOf("[G1]", "  a", "  b", "c", "[G2]", "  d", "e", "x", "y"), down.text())
        assertEquals(listOf("[G1]", "  a", "  b", "c", "[G2]", "  d", "e"), drawer())
        // and back up over c
        val up = drag("G2", "c")
        assertEquals(listOf("[G1]", "  a", "  b", "[G2]", "  d", "c", "e", "x", "y"), up.text())
        assertEquals(listOf("[G1]", "  a", "  b", "[G2]", "  d", "c", "e"), drawer())
    }

    @Test
    fun dragAGroupPastAnotherGroup() = runTest {
        setup()
        // G1 down: its next block is G2 (header first)
        drag("G1", "G2")
        assertEquals(listOf("[G2]", "  d", "[G1]", "  a", "  b", "c", "e"), drawer())
        // the group picker follows
        assertEquals(listOf("G2", "G1"), store.get("acc").groups.map { it.name })
        // G1 up again: the row above it is d, the last list of G2
        drag("G1", "d")
        assertEquals(listOf("[G1]", "  a", "  b", "[G2]", "  d", "c", "e"), drawer())
    }

    @Test
    fun dragAnUngroupedListAboveTheFirstGroupAndBetweenGroups() = runTest {
        setup()
        // e up over c, then over d (last list of G2): between G1 and G2
        drag("e", "c", "d")
        assertEquals(listOf("[G1]", "  a", "  b", "e", "[G2]", "  d", "c"), drawer())
        // further up over b: above the first group
        drag("e", "b")
        assertEquals(listOf("e", "[G1]", "  a", "  b", "[G2]", "  d", "c"), drawer())
        // the same as the list settings buttons see it
        assertEquals(false to true, store.get("acc").canMoveList("e"))
    }

    @Test
    fun dragAListInsideAGroup() = runTest {
        setup()
        drag("b", "a")
        assertEquals(listOf("[G1]", "  b", "  a", "[G2]", "  d", "c", "e"), drawer())
        // it wrote the usual list order, which the drawer uses inside the group
        assertEquals(listOf("b", "a", "d", "c", "e"), calendars)
    }

    @Test
    fun aListInAGroupStaysInItsGroup() = runTest {
        setup()
        val rows = rows()
        val a = rows.row("a")
        assertFalse(ListGroupDrag.canDrop(rows, a, rows.row("G1")))
        assertFalse(ListGroupDrag.canDrop(rows, a, rows.row("G2")))
        assertFalse(ListGroupDrag.canDrop(rows, a, rows.row("d")))
        assertFalse(ListGroupDrag.canDrop(rows, a, rows.row("c")))
        assertTrue(ListGroupDrag.canDrop(rows, a, rows.row("b")))
        assertSame(rows, ListGroupDrag.move(rows, a, rows.row("c")))
    }

    @Test
    fun aBlockDoesNotDropOnItsOwnListsOrAnotherAccount() = runTest {
        setup()
        val rows = rows()
        assertFalse(ListGroupDrag.canDrop(rows, rows.row("G1"), rows.row("a")))
        assertFalse(ListGroupDrag.canDrop(rows, rows.row("e"), rows.row("x")))
        assertFalse(ListGroupDrag.canDrop(rows, rows.row("G2"), rows.row("x")))
    }

    @Test
    fun accountWithoutGroupsIsNotHandled() = runTest {
        setup()
        val rows = rows()
        assertFalse(ListGroupDrag.handles(rows, rows.row("x")))
        assertTrue(ListGroupDrag.handles(rows, rows.row("c")))
        assertTrue(ListGroupDrag.handles(rows, rows.row("G1")))
        // no groups at all: the rows are the lists as before, nothing is handled
        val plain = calendars.map { list(it) }.withListGroups("acc", AccountListGroups())
        assertTrue(plain.none { ListGroupDrag.handles(plain, it) })
    }

    @Test
    fun blockOrderAndListsFromRows() = runTest {
        setup()
        val rows = rows()
        val g = store.get("acc").groups
        assertEquals(listOf("g:${g[0].id}", "g:${g[1].id}", "l:c", "l:e"), ListGroupDrag.blockOrder(rows, "acc"))
        assertEquals(listOf("a", "b", "d", "c", "e"), ListGroupDrag.lists(rows, "acc").map { it.calendar.uuid })
        assertEquals(emptyList(), ListGroupDrag.blockOrder(rows, "other"))
    }
}
