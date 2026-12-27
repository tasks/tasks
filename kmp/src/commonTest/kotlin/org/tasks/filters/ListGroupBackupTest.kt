package org.tasks.filters

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tasks.InMemoryDataStore
import org.tasks.data.entity.CaldavCalendar
import org.tasks.preferences.TasksPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ListGroupBackupTest {

    private var time = 0L
    private fun newStore() = ListGroupStore(TasksPreferences(InMemoryDataStore())) { time }

    private val oldCalendars = listOf(
        CaldavCalendar(uuid = "old-c1", account = "old-acc", url = "col-1"),
        CaldavCalendar(uuid = "old-c2", account = "old-acc", url = "col-2"),
        CaldavCalendar(uuid = "old-c3", account = "old-acc", url = "col-3"),
        CaldavCalendar(uuid = "local-1", account = "local-acc", url = null),
    )

    /** What the exporter writes and the importer reads back. */
    private fun roundTrip(backup: List<ListGroupsBackup>): List<ListGroupsBackup> =
        decodeListGroupsBackup(Json.encodeToString(ListSerializer(ListGroupsBackup.serializer()), backup))

    private suspend fun exported(): List<ListGroupsBackup> {
        val store = newStore()
        val work = store.createGroup("old-acc", "Work", "old-c1")
        store.createGroup("old-acc", "Home", "old-c2")
        store.setGroup("old-acc", "old-c3", work.id)
        store.toggleCollapsed("old-acc", work.id)
        store.createGroup("old-acc", "Empty")
        store.moveGroup("old-acc", work.id, 1) // Home, Work, Empty
        store.createGroup("local-acc", "Mine", "local-1")
        store.setGroup("old-acc", "deleted-list", work.id) // stale entry, not exported
        return roundTrip(store.exportBackup(oldCalendars))
    }

    /** New install: same account found under a new uuid, lists found by url; col-3 not synced yet. */
    private val newCalendars = mapOf(
        "col-1" to "new-c1",
        "col-2" to "new-c2",
    )

    private suspend fun ListGroupStore.importInto(backup: List<ListGroupsBackup>) =
        importBackup(
            backup,
            resolveAccount = { mapOf("old-acc" to "new-acc", "local-acc" to "local-acc")[it] },
            resolveCalendar = { account, calendar, url ->
                when (account) {
                    "new-acc" -> newCalendars[url]
                    "local-acc" -> calendar.takeIf { it == "local-1" }
                    else -> null
                }
            },
        )

    @Test
    fun exportUsesPortableKeysAndSkipsStaleLists() = runTest {
        val backup = exported()
        val acc = backup.single { it.account == "old-acc" }
        assertEquals(listOf("Home", "Work", "Empty"), acc.groups.map { it.name })
        assertEquals(listOf("col-1", "col-2", "col-3"), acc.lists.map { it.url })
        assertTrue(acc.lists.none { it.calendar == "deleted-list" })
        assertEquals(listOf(ListGroupBackupList("local-1", null, backup.single { it.account == "local-acc" }.groups[0].id)),
            backup.single { it.account == "local-acc" }.lists)
    }

    @Test
    fun roundTripIntoAFreshDevice() = runTest {
        val store = newStore()
        val result = store.importInto(exported())

        val groups = store.get("new-acc")
        assertEquals(listOf("Home", "Work", "Empty"), groups.groups.map { it.name })
        assertEquals(listOf(false, true, false), groups.groups.map { it.collapsed })
        assertEquals("Work", groups.groupOf("new-c1")?.name)
        assertEquals("Home", groups.groupOf("new-c2")?.name)
        assertEquals("Mine", store.get("local-acc").groupOf("local-1")?.name)
        // col-3 is not there yet: it waits
        assertEquals(mapOf("col-3" to groups.groups[1].id), store.pending("new-acc"))
        assertEquals(1, result.pending)
        assertEquals(3, result.lists)
    }

    @Test
    fun pendingListJoinsItsGroupWhenItAppears() = runTest {
        val store = newStore()
        store.importInto(exported())

        // first drawer build before the sync: still missing, still waiting
        store.applyPending(mapOf("new-acc" to mapOf("new-c1" to "col-1", "new-c2" to "col-2")))
        assertEquals(1, store.pending("new-acc").size)

        // after the sync the list is there
        store.applyPending(mapOf("new-acc" to mapOf("new-c1" to "col-1", "new-c2" to "col-2", "new-c3" to "col-3")))
        assertEquals("Work", store.get("new-acc").groupOf("new-c3")?.name)
        assertTrue(store.pending("new-acc").isEmpty())
    }

    @Test
    fun pendingIsDroppedWithItsGroupOrAccount() = runTest {
        val store = newStore()
        store.importInto(exported())
        val work = store.get("new-acc").groups.single { it.name == "Work" }
        store.deleteGroup("new-acc", work.id)
        store.applyPending(mapOf("new-acc" to emptyMap()))
        assertTrue(store.pending("new-acc").isEmpty())

        store.importInto(exported())
        assertEquals(1, store.pending("new-acc").size)
        store.prune(mapOf("local-acc" to listOf("local-1")))
        // missing for a moment is not gone
        assertEquals(1, store.pending("new-acc").size)
        time += ListGroupStore.MISSING_GRACE_MS
        store.prune(mapOf("local-acc" to listOf("local-1")))
        assertTrue(store.pending("new-acc").isEmpty())
    }

    @Test
    fun mergeKeepsWhatIsOnTheDevice() = runTest {
        val store = newStore()
        val school = store.createGroup("new-acc", "School", "new-c2")
        val home = store.createGroup("new-acc", "home") // same name as the backup's, other case
        store.toggleCollapsed("new-acc", home.id)

        store.importInto(exported())

        val groups = store.get("new-acc")
        // device's groups first, unchanged; backup's Home is the device's home; others appended
        assertEquals(listOf("School", "home", "Work", "Empty"), groups.groups.map { it.name })
        assertTrue(groups.groups[1].collapsed)
        assertEquals(school.id, groups.lists["new-c2"]) // already in a group: stays
        assertEquals("Work", groups.groupOf("new-c1")?.name)
    }

    @Test
    fun importingTwiceChangesNothing() = runTest {
        val store = newStore()
        store.importInto(exported())
        val once = store.get("new-acc")
        store.importInto(exported())
        assertEquals(once, store.get("new-acc"))
        assertEquals(1, store.pending("new-acc").size)
    }

    @Test
    fun unknownAccountIsSkipped() = runTest {
        val store = newStore()
        val result = store.importBackup(exported(), resolveAccount = { null }, resolveCalendar = { _, _, _ -> null })
        assertEquals(0, result.accounts)
        assertTrue(store.all().isEmpty())
    }

    @Test
    fun badDataIsSkippedNotFatal() = runTest {
        assertEquals(emptyList(), decodeListGroupsBackup("{not json"))
        assertEquals(emptyList(), decodeListGroupsBackup("\"text\""))
        assertEquals(emptyList(), decodeListGroupsBackup("{}"))
        val mixed = decodeListGroupsBackup(
            """[42, {"groups":[]}, {"account":"old-acc","groups":[{"id":"g","name":"G"},{"id":"","name":"no id"}],
               "lists":[{"calendar":"x","url":"col-1","group":"g"},{"calendar":"y","group":"unknown"}],"future":1}]"""
        )
        assertEquals(1, mixed.size)
        val store = newStore()
        val result = store.importInto(mixed)
        assertEquals(listOf("G"), store.get("new-acc").groups.map { it.name })
        assertEquals("G", store.get("new-acc").groupOf("new-c1")?.name)
        assertEquals(1, result.dropped)
    }

    @Test
    fun oldBackupWithoutGroupsChangesNothing() = runTest {
        val store = newStore()
        val mine = store.createGroup("new-acc", "Mine", "new-c1")
        val result = store.importInto(emptyList())
        assertEquals(0, result.accounts)
        assertEquals(listOf(mine), store.get("new-acc").groups)
        assertEquals(mapOf("new-c1" to mine.id), store.get("new-acc").lists)
    }

    @Test
    fun nothingToExportWithoutGroups() = runTest {
        assertEquals(emptyList(), newStore().exportBackup(oldCalendars))
    }
}
