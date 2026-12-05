package org.tasks.compose.drawer

import org.tasks.compose.drawer.DrawerDrag.Line
import org.tasks.compose.drawer.DrawerDrag.Move
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.CaldavFilter
import org.tasks.filters.DrawerLayout
import org.tasks.filters.DrawerLayout.ListDrop.InGroup
import org.tasks.filters.DrawerLayout.ListDrop.Ungrouped
import org.tasks.filters.NavigationDrawerSubheader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where a drag in the navigation drawer lands ([DrawerDrag]). */
class DrawerDragTest {
    private val account = CaldavAccount(uuid = "acc")
    private val other = CaldavAccount(uuid = "other")

    private fun header(id: String) = DrawerItem.Header(
        title = id,
        collapsed = false,
        header = NavigationDrawerSubheader(id, false, false, NavigationDrawerSubheader.SubheaderType.CALDAV, id, 0),
    )

    private fun list(uuid: String, indented: Boolean = false, account: CaldavAccount = this.account) =
        DrawerItem.Filter(
            title = uuid,
            icon = null,
            indented = indented,
            filter = CaldavFilter(calendar = CaldavCalendar(uuid = uuid, name = uuid, account = account.uuid), account = account),
        )

    private fun group(id: String, lists: List<String>, collapsed: Boolean = false) =
        DrawerItem.Group(title = id, collapsed = collapsed, accountUuid = "acc", groupId = id, lists = lists)

    /** 0 header, 1 [g1], 2 a, 3 b, 4 [g2] folded (d), 5 c, 6 e, 7 other header, 8 x */
    private val items = listOf(
        header("acc"),
        group("g1", listOf("a", "b")),
        list("a", indented = true),
        list("b", indented = true),
        group("g2", listOf("d"), collapsed = true),
        list("c"),
        list("e"),
        header("other"),
        list("x", account = other),
    )

    private fun DrawerLayout.text(): String = blocks.joinToString(" ") {
        when (it) {
            is DrawerLayout.GroupBlock -> "${it.groupId}(${it.lists.joinToString(",")})"
            is DrawerLayout.ListBlock -> it.calendar
        }
    }

    private fun dropped(dragged: Int, over: Int, fraction: Float): String =
        DrawerDrag.apply(items, "acc", DrawerDrag.target(items, dragged, over, fraction)!!.move).text()

    @Test
    fun onlyGroupsAndListsOfAccountsWithGroupsDrag() {
        assertTrue(DrawerDrag.canDrag(items, 1))
        assertTrue(DrawerDrag.canDrag(items, 2))
        assertTrue(DrawerDrag.canDrag(items, 5))
        assertFalse(DrawerDrag.canDrag(items, 0))
        assertFalse(DrawerDrag.canDrag(items, 7))
        assertFalse(DrawerDrag.canDrag(items, 8))
        // an account without any group: nothing drags (stock drawer)
        val plain = listOf(header("acc"), list("a"), list("c"))
        assertFalse(plain.indices.any { DrawerDrag.canDrag(plain, it) })
    }

    @Test
    fun layoutIncludesTheListsOfAFoldedGroup() {
        assertEquals("g1(a,b) g2(d) c e", DrawerDrag.layout(items, "acc").text())
    }

    @Test
    fun ontoAnOpenGroupRowGoesFirstInTheGroup() {
        val drop = DrawerDrag.target(items, 5, 1, 0.6f)!!
        assertEquals(Move.List("c", InGroup("g1", "a")), drop.move)
        assertEquals("g1", drop.highlightGroup)
        assertEquals(Line(1, below = true), drop.line)
        assertEquals("g1(c,a,b) g2(d) e", dropped(5, 1, 0.6f))
    }

    @Test
    fun theTopEdgeOfAGroupRowIsAboveTheGroup() {
        val drop = DrawerDrag.target(items, 6, 4, 0.1f)!!
        assertEquals(Move.List("e", Ungrouped("g:g2")), drop.move)
        assertNull(drop.highlightGroup)
        assertEquals(Line(4, below = false), drop.line)
        assertEquals("g1(a,b) e g2(d) c", dropped(6, 4, 0.1f))
    }

    @Test
    fun ontoAFoldedGroupGoesAtTheEnd() {
        val drop = DrawerDrag.target(items, 5, 4, 0.5f)!!
        assertEquals(Move.List("c", InGroup("g2")), drop.move)
        assertEquals("g2", drop.highlightGroup)
        assertNull(drop.line)
        assertEquals("g1(a,b) g2(d,c) e", dropped(5, 4, 0.5f))
        // from another group too
        assertEquals("g1(b) g2(d,a) c e", dropped(2, 4, 0.9f))
    }

    @Test
    fun amongTheListsOfAGroup() {
        // c over the top half of b: into g1 before b
        val drop = DrawerDrag.target(items, 5, 3, 0.2f)!!
        assertEquals(Move.List("c", InGroup("g1", "b")), drop.move)
        assertEquals("g1", drop.highlightGroup)
        assertEquals(Line(3, below = false), drop.line)
        assertEquals("g1(a,c,b) g2(d) e", dropped(5, 3, 0.2f))
        // over the bottom half of b: the end of g1
        assertEquals("g1(a,b,c) g2(d) e", dropped(5, 3, 0.8f))
    }

    @Test
    fun reorderInsideItsGroup() {
        assertEquals("g1(b,a) g2(d) c e", dropped(2, 3, 0.7f))
        assertEquals("g1(b,a) g2(d) c e", dropped(3, 2, 0.3f))
    }

    @Test
    fun outOfAGroupAmongTheBlocks() {
        val drop = DrawerDrag.target(items, 2, 6, 0.3f)!!
        assertEquals(Move.List("a", Ungrouped("l:e")), drop.move)
        assertNull(drop.highlightGroup)
        assertEquals("g1(b) g2(d) c a e", dropped(2, 6, 0.3f))
        // the bottom half of the account's last list: the end
        assertEquals("g1(b) g2(d) c e a", dropped(2, 6, 0.7f))
        // the top half of the next account's header: the end of this account
        assertEquals(Line(6, below = true), DrawerDrag.target(items, 2, 7, 0.2f)!!.line)
        assertEquals("g1(b) g2(d) c e a", dropped(2, 7, 0.2f))
    }

    @Test
    fun nowhereOutsideTheAccount() {
        assertNull(DrawerDrag.target(items, 2, 7, 0.8f))
        assertNull(DrawerDrag.target(items, 2, 8, 0.5f))
        assertNull(DrawerDrag.target(items, 2, 0, 0.5f))
        assertNull(DrawerDrag.target(items, 2, 2, 0.5f))
        // a list of an account without groups does not drag
        assertNull(DrawerDrag.target(items, 8, 5, 0.5f))
    }

    @Test
    fun aGroupMovesAsABlock() {
        // g2 over the upper half of g1's rows (1..3): before g1
        val drop = DrawerDrag.target(items, 4, 2, 0.2f)!!
        assertEquals(Move.Block("g:g2", "g:g1"), drop.move)
        assertEquals(Line(1, below = false), drop.line)
        assertNull(drop.highlightGroup)
        assertEquals("g2(d) g1(a,b) c e", dropped(4, 2, 0.2f))
        // g1 over the top half of e: above that ungrouped list
        assertEquals("g2(d) c g1(a,b) e", dropped(1, 6, 0.3f))
        // g1 over the bottom half of e: the end
        assertEquals("g2(d) c e g1(a,b)", dropped(1, 6, 0.7f))
        // g2 over the top half of c: already there, unchanged
        assertEquals("g1(a,b) g2(d) c e", dropped(4, 5, 0.2f))
        // never onto its own lists
        assertNull(DrawerDrag.target(items, 1, 3, 0.5f))
    }

    @Test
    fun belowTheLastRow() {
        val last = listOf(header("acc"), group("g1", listOf("a")), list("a", indented = true), list("c"))
        val drop = DrawerDrag.target(last, 2, last.size, 0f)!!
        assertEquals(Move.List("a", Ungrouped(null)), drop.move)
        assertEquals(Line(3, below = true), drop.line)
    }
}
