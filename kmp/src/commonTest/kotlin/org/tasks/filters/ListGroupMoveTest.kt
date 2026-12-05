package org.tasks.filters

import kotlinx.coroutines.test.runTest
import org.tasks.InMemoryDataStore
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.DrawerLayout.GroupBlock
import org.tasks.filters.DrawerLayout.ListBlock
import org.tasks.filters.DrawerLayout.ListDrop.InGroup
import org.tasks.filters.DrawerLayout.ListDrop.Ungrouped
import org.tasks.preferences.TasksPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** Moves of lists and groups by drag and drop ([DrawerLayout]), and how they are stored. */
class ListGroupMoveTest {
    private val account = CaldavAccount(uuid = "acc")
    private val store = ListGroupStore(TasksPreferences(InMemoryDataStore()))

    /** G1 (a, b), G2 (d), c, e */
    private val layout = DrawerLayout(
        listOf(GroupBlock("g1", listOf("a", "b")), GroupBlock("g2", listOf("d")), ListBlock("c"), ListBlock("e"))
    )

    private fun DrawerLayout.text(): String = blocks.joinToString(" ") {
        when (it) {
            is GroupBlock -> "${it.groupId}(${it.lists.joinToString(",")})"
            is ListBlock -> it.calendar
        }
    }

    @Test
    fun intoAGroupAtAPosition() {
        assertEquals("g1(a,c,b) g2(d) e", layout.movedList("c", InGroup("g1", "b")).text())
        assertEquals("g1(c,a,b) g2(d) e", layout.movedList("c", InGroup("g1", "a")).text())
    }

    @Test
    fun intoAGroupAtTheEnd() {
        // e.g. dropped on a folded group's row
        assertEquals("g1(a,b) g2(d,e) c", layout.movedList("e", InGroup("g2")).text())
    }

    @Test
    fun outOfAGroup() {
        assertEquals("g1(b) g2(d) c a e", layout.movedList("a", Ungrouped("l:e")).text())
        assertEquals("a g1(b) g2(d) c e", layout.movedList("a", Ungrouped("g:g1")).text())
        assertEquals("g1(b) g2(d) c e a", layout.movedList("a", Ungrouped(null)).text())
    }

    @Test
    fun betweenGroups() {
        // from g1 into g2
        assertEquals("g1(b) g2(a,d) c e", layout.movedList("a", InGroup("g2", "d")).text())
        // an ungrouped list between the two groups
        assertEquals("g1(a,b) e g2(d) c", layout.movedList("e", Ungrouped("g:g2")).text())
    }

    @Test
    fun reorderInsideAGroup() {
        assertEquals("g1(b,a) g2(d) c e", layout.movedList("b", InGroup("g1", "a")).text())
        assertEquals("g1(b,a) g2(d) c e", layout.movedList("a", InGroup("g1")).text())
    }

    @Test
    fun droppedOnItsOwnPlaceIsUnchanged() {
        assertSame(layout, layout.movedList("a", InGroup("g1", "a")))
        assertSame(layout, layout.movedList("c", Ungrouped("l:c")))
        assertSame(layout, layout.movedList("zz", Ungrouped(null)))
        assertSame(layout, layout.movedList("a", InGroup("nope")))
        assertSame(layout, layout.movedBlock("g:g1", "g:g1"))
    }

    @Test
    fun groupBlockMove() {
        assertEquals("g2(d) c g1(a,b) e", layout.movedBlock("g:g1", "l:e").text())
        assertEquals("g1(a,b) g2(d) e c", layout.movedBlock("l:c", null).text())
        assertEquals("g2(d) g1(a,b) c e", layout.movedBlock("g:g2", "g:g1").text())
        assertEquals("g1(a,b) c e g2(d)", layout.movedBlock("g:g2", null).text())
    }

    @Test
    fun listsInShownOrder() {
        assertEquals(listOf("a", "b", "d", "c", "e"), layout.lists)
        assertEquals(listOf("g:g1", "g:g2", "l:c", "l:e"), layout.order)
        assertEquals("g1", layout.groupOf("b"))
        assertEquals(null, layout.groupOf("c"))
    }

    private fun drawer(calendars: List<String>, groups: AccountListGroups): List<String> {
        var inGroup = emptySet<Filter>()
        return calendars
            .map { CaldavFilter(calendar = CaldavCalendar(uuid = it, name = it, account = "acc"), account = account) }
            .withListGroups("acc", groups)
            .map { item ->
                when (item) {
                    is ListGroupHeader -> "[${item.group.name}]".also { inGroup = item.children.toSet() }
                    is CaldavFilter -> if (item in inGroup) "  ${item.calendar.uuid}" else item.calendar.uuid!!
                    else -> error(item)
                }
            }
    }

    @Test
    fun storedLayoutIsWhatTheDrawerShowsAfterARestart() = runTest {
        val g1 = store.createGroup("acc", "G1", "a")
        store.setGroup("acc", "b", g1.id)
        val g2 = store.createGroup("acc", "G2", "d")
        store.toggleCollapsed("acc", g2.id)
        var calendars = listOf("a", "b", "c", "d", "e")
        store.prune(mapOf("acc" to calendars))
        val before = DrawerLayout.of(store.get("acc"), calendars)
        // the folded group still has its list
        assertEquals("${g1.id}(a,b) ${g2.id}(d) c e", before.text())

        // e into the folded G2 (at its end), a out of G1 to above G1, then G2 to above a
        val after = before
            .movedList("e", InGroup(g2.id))
            .movedList("a", Ungrouped("g:${g1.id}"))
            .movedBlock("g:${g2.id}", "l:a")
        store.setLayout("acc", after)
        calendars = after.lists // the usual list order field, as written on drop

        // read back as after a restart: same layout, same drawer
        val stored = ListGroupStore.decode(ListGroupStore.encode(store.get("acc")))
        assertEquals(after, DrawerLayout.of(stored, calendars))
        assertEquals(listOf("[G2]", "a", "[G1]", "  b", "c"), drawer(calendars, stored))
        assertEquals(true, stored.groups.first { it.id == g2.id }.collapsed)
        // the group picker follows the drawer order
        assertEquals(listOf("G2", "G1"), stored.groups.map { it.name })
    }

    @Test
    fun withLayoutKeepsListsItDoesNotShowAndDoesNothingWithoutGroups() {
        val groups = AccountListGroups(
            groups = listOf(ListGroup("g1", "G1")),
            lists = mapOf("a" to "g1", "hidden" to "g1"),
            ordered = true,
        )
        val result = groups.withLayout(DrawerLayout(listOf(ListBlock("a"), GroupBlock("g1", emptyList()))))
        assertEquals(mapOf("hidden" to "g1"), result.lists)
        assertEquals(listOf("l:a", "g:g1"), result.order)
        val none = AccountListGroups()
        assertSame(none, none.withLayout(layout))
    }
}
