package org.tasks.filters

import kotlinx.coroutines.test.runTest
import org.tasks.InMemoryDataStore
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.preferences.TasksPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListGroupsTest {
    private val account = CaldavAccount(uuid = "acc")

    private fun list(uuid: String, name: String = uuid) =
        CaldavFilter(calendar = CaldavCalendar(uuid = uuid, name = name, account = "acc"), account = account)

    private val a = list("a")
    private val b = list("b")
    private val c = list("c")
    private val d = list("d")

    @Test
    fun noGroupsLeavesTheListsAsTheyAre() {
        assertEquals(listOf(a, b), listOf(a, b).withListGroups("acc", AccountListGroups()))
    }

    @Test
    fun anOldValueShowsGroupsByNameThenTheUngroupedLists() {
        val groups = AccountListGroups(
            groups = listOf(ListGroup("g2", "Work"), ListGroup("g1", "Home")),
            lists = mapOf("c" to "g2", "a" to "g1", "d" to "g1"),
        )
        val items = listOf(a, b, c, d).withListGroups("acc", groups)
        assertEquals(
            listOf(
                ListGroupHeader("acc", ListGroup("g1", "Home"), listOf(a, d), isFirst = true),
                a, d,
                // not last: the ungrouped list b is a block after it
                ListGroupHeader("acc", ListGroup("g2", "Work"), listOf(c)),
                c,
                b,
            ),
            items,
        )
    }

    @Test
    fun aCollapsedGroupHidesItsLists() {
        val groups = AccountListGroups(
            groups = listOf(ListGroup("g1", "Home", collapsed = true)),
            lists = mapOf("a" to "g1"),
        )
        assertEquals(
            listOf(ListGroupHeader("acc", ListGroup("g1", "Home", true), listOf(a), true, false), b),
            listOf(a, b).withListGroups("acc", groups),
        )
    }

    @Test
    fun anEmptyGroupStillShows() {
        val groups = AccountListGroups(groups = listOf(ListGroup("g1", "Empty")))
        assertEquals(
            listOf(ListGroupHeader("acc", ListGroup("g1", "Empty"), emptyList(), true, false), a),
            listOf(a).withListGroups("acc", groups),
        )
    }

    @Test
    fun staleEntriesAreIgnored() {
        val groups = AccountListGroups(
            groups = listOf(ListGroup("g1", "Home")),
            lists = mapOf("gone" to "g1", "a" to "no-such-group"),
        )
        assertEquals(
            listOf(ListGroupHeader("acc", ListGroup("g1", "Home"), emptyList(), true, false), a),
            listOf(a).withListGroups("acc", groups),
        )
        assertEquals(
            AccountListGroups(groups = listOf(ListGroup("g1", "Home"))),
            groups.pruned(setOf("a")),
        )
    }

    @Test
    fun groupsSortNaturally() {
        val groups = AccountListGroups(
            groups = listOf(ListGroup("1", "Group 10"), ListGroup("2", "group 9"), ListGroup("3", "Alpha")),
        )
        assertEquals(listOf("Alpha", "group 9", "Group 10"), groups.inManualOrder().groups.map { it.name })
    }

    @Test
    fun unreadableValueMeansNoGroups() {
        assertEquals(AccountListGroups(), ListGroupStore.decode("{not json"))
        assertEquals(AccountListGroups(), ListGroupStore.decode(""))
    }

    @Test
    fun storeRoundTrip() = runTest {
        val store = ListGroupStore(TasksPreferences(InMemoryDataStore()))
        val home = store.createGroup("acc", "  Home ", "a")
        assertEquals("Home", home.name)
        store.setGroup("acc", "b", home.id)
        store.toggleCollapsed("acc", home.id)
        store.renameGroup("acc", home.id, "House")

        val groups = store.get("acc")
        assertEquals(listOf(ListGroup(home.id, "House", collapsed = true)), groups.groups)
        assertEquals(home.id, groups.groupOf("a")?.id)
        assertEquals(home.id, groups.groupOf("b")?.id)

        store.setGroup("acc", "b", null)
        assertNull(store.get("acc").groupOf("b"))
        assertTrue(store.get("other").isEmpty)
    }

    @Test
    fun deletingAGroupKeepsTheListsUngrouped() = runTest {
        val store = ListGroupStore(TasksPreferences(InMemoryDataStore()))
        val home = store.createGroup("acc", "Home", "a")
        val work = store.createGroup("acc", "Work", "b")
        store.deleteGroup("acc", home.id)

        val groups = store.get("acc")
        assertEquals(listOf(work), groups.groups)
        assertNull(groups.groupOf("a"))
        assertEquals(work.id, groups.groupOf("b")?.id)
    }

    @Test
    fun pruneForgetsGoneAccountsAndLists() = runTest {
        val preferences = TasksPreferences(InMemoryDataStore())
        var time = 1_000L
        val store = ListGroupStore(preferences) { time }
        val home = store.createGroup("acc", "Home", "a")
        store.setGroup("acc", "gone", home.id)
        store.createGroup("old-account", "Old", "x")

        store.prune(mapOf("acc" to listOf("a", "b")))
        // missing for a moment is not gone
        assertEquals(mapOf("a" to home.id, "gone" to home.id), store.get("acc").lists)
        assertEquals(2, preferences.stringsByPrefixNow(ListGroupStore.PREFIX).size)

        time += ListGroupStore.MISSING_GRACE_MS
        store.prune(mapOf("acc" to listOf("a", "b")))

        assertEquals(mapOf("a" to home.id), store.get("acc").lists)
        assertEquals(listOf(home), store.get("acc").groups)
        assertEquals(setOf(ListGroupStore.PREFIX + "acc"), preferences.stringsByPrefixNow(ListGroupStore.PREFIX).keys)
    }
}
