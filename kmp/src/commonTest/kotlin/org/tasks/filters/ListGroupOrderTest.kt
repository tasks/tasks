package org.tasks.filters

import kotlinx.coroutines.test.runTest
import org.tasks.InMemoryDataStore
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.preferences.TasksPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ListGroupOrderTest {
    private val account = CaldavAccount(uuid = "acc")

    private fun list(uuid: String) =
        CaldavFilter(calendar = CaldavCalendar(uuid = uuid, name = uuid, account = "acc"), account = account)

    private val store = ListGroupStore(TasksPreferences(InMemoryDataStore()))

    private suspend fun names() = store.get("acc").groups.map { it.name }

    @Test
    fun newGroupsGoToTheEnd() = runTest {
        store.createGroup("acc", "Zebra")
        store.createGroup("acc", "Apple")
        store.createGroup("acc", "Mango")
        assertEquals(listOf("Zebra", "Apple", "Mango"), names())
    }

    @Test
    fun moveUpAndDown() = runTest {
        store.createGroup("acc", "A")
        val b = store.createGroup("acc", "B")
        val c = store.createGroup("acc", "C")

        store.moveGroup("acc", c.id, -1)
        assertEquals(listOf("A", "C", "B"), names())
        store.moveGroup("acc", c.id, -1)
        assertEquals(listOf("C", "A", "B"), names())
        store.moveGroup("acc", b.id, -1)
        assertEquals(listOf("C", "B", "A"), names())
        store.moveGroup("acc", c.id, 1)
        assertEquals(listOf("B", "C", "A"), names())
    }

    @Test
    fun moveAtTheEndsDoesNothing() = runTest {
        val a = store.createGroup("acc", "A")
        val b = store.createGroup("acc", "B")
        store.moveGroup("acc", a.id, -1)
        store.moveGroup("acc", b.id, 1)
        store.moveGroup("acc", "unknown", 1)
        assertEquals(listOf("A", "B"), names())
    }

    @Test
    fun drawerFollowsTheManualOrderAndMarksTheEnds() = runTest {
        val z = store.createGroup("acc", "Zebra", "a")
        val m = store.createGroup("acc", "Mango", "b")
        val y = store.createGroup("acc", "Yak")
        val items = listOf(list("a"), list("b"), list("c")).withListGroups("acc", store.get("acc"))
        val headers = items.filterIsInstance<ListGroupHeader>()
        assertEquals(listOf(z.id, m.id, y.id), headers.map { it.group.id })
        assertEquals(listOf(true, false, false), headers.map { it.isFirst })
        // the ungrouped list c is the last block
        assertEquals(listOf(false, false, false), headers.map { it.isLast })
        // groups first, then the ungrouped list
        assertEquals("c", (items.last() as CaldavFilter).calendar.uuid)
    }

    @Test
    fun oldValueIsSortedByNameOnceThenKeepsTheManualOrder() = runTest {
        val preferences = TasksPreferences(InMemoryDataStore())
        val store = ListGroupStore(preferences)
        // as stored before groups had an order: no "ordered" field, shown sorted by name
        preferences.updateString(androidx.datastore.preferences.core.stringPreferencesKey(ListGroupStore.PREFIX + "acc")) {
            """{"groups":[{"id":"w","name":"Work"},{"id":"h","name":"Home"},{"id":"s","name":"School 10"},{"id":"t","name":"School 9"}],"lists":{"a":"w"}}"""
        }
        val old = store.get("acc")
        assertEquals(listOf("Home", "School 9", "School 10", "Work"), old.groups.map { it.name })
        assertEquals("w", old.lists["a"])

        store.moveGroup("acc", "w", -1)
        assertEquals(listOf("Home", "School 9", "Work", "School 10"), store.get("acc").groups.map { it.name })
        val stored = preferences.stringsByPrefixNow(ListGroupStore.PREFIX).getValue(ListGroupStore.PREFIX + "acc")
        assertTrue(stored.contains("\"ordered\":true"), stored)
        // a new group goes after the moved ones, not into name order
        store.createGroup("acc", "Alpha")
        assertEquals("Alpha", store.get("acc").groups.last().name)
    }

    @Test
    fun movedKeepsListsAndFoldedState() {
        val groups = AccountListGroups(
            groups = listOf(ListGroup("1", "A", collapsed = true), ListGroup("2", "B")),
            lists = mapOf("x" to "1"),
            ordered = true,
        )
        val moved = groups.moved("1", 1)
        assertEquals(listOf("2", "1"), moved.groups.map { it.id })
        assertTrue(moved.groups.last().collapsed)
        assertEquals(groups.lists, moved.lists)
        assertFalse(moved.groups.first().collapsed)
    }
}
