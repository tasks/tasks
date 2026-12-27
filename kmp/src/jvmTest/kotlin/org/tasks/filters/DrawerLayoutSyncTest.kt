package org.tasks.filters

import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.tasks.InMemoryDataStore
import org.tasks.data.NO_ORDER
import org.tasks.data.db.Database
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_ETEBASE
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.AccountListGroups.Companion.groupKey
import org.tasks.filters.AccountListGroups.Companion.listKey
import org.tasks.preferences.TasksPreferences
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DrawerLayoutSyncTest {

    /** The server side: one place with one document, an etag (revision) and an stoken. */
    private class FakeServer {
        var collection: String? = null
        var content: String? = null
        var revision = 0
        var creates = 0
        var updates = 0
        val fetches = ArrayList<String?>()
        /** Changed by someone else right after the next fetch. */
        var changeAfterFetch: (() -> Unit)? = null
        var failWith: Exception? = null

        val stoken: String? get() = collection?.let { "s$revision" }

        fun doc(): DrawerLayoutDocument? =
            (DrawerLayoutDocument.decode(content) as? DrawerLayoutDocument.Decoded.Ok)?.document
    }

    private class FakeRemote(private val server: FakeServer) : LayoutRemote {
        private var fetchedRevision = -1

        override suspend fun fetch(stoken: String?): LayoutRemote.Fetch {
            server.failWith?.let { throw it }
            server.fetches.add(stoken)
            val result = when {
                stoken != null && stoken == server.stoken -> LayoutRemote.Fetch.Unchanged(stoken)
                server.collection == null -> LayoutRemote.Fetch.Missing(server.stoken)
                else -> LayoutRemote.Fetch.Found(server.collection!!, server.content, server.stoken)
            }
            fetchedRevision = server.revision
            server.changeAfterFetch?.let {
                server.changeAfterFetch = null
                it()
            }
            return result
        }

        override suspend fun create(content: String): String {
            server.creates++
            server.collection = "col-${server.creates}"
            server.content = content
            server.revision++
            return server.collection!!
        }

        override suspend fun update(found: LayoutRemote.Fetch.Found, content: String) {
            if (fetchedRevision != server.revision) throw LayoutConflict()
            server.updates++
            server.content = content
            server.revision++
        }
    }

    /** One install of the app: its own database and preferences, the same account and lists. */
    private inner class Device {
        val db = Room.inMemoryDatabaseBuilder<Database>()
            .setDriver(BundledSQLiteDriver())
            .addCallback(Database.CALLBACK)
            .build()
        val caldavDao = db.caldavDao()
        val preferences = TasksPreferences(InMemoryDataStore())
        val store = ListGroupStore(preferences)
        val sync = DrawerLayoutSync(preferences, caldavDao) { 1000L }
        lateinit var account: String

        suspend fun setUp(vararg lists: String) {
            account = "acc-" + System.identityHashCode(this)
            caldavDao.insert(CaldavAccount(uuid = account, accountType = TYPE_ETEBASE, name = "test"))
            lists.forEach { addList(it) }
        }

        suspend fun addList(uid: String) {
            caldavDao.insert(CaldavCalendar(account = account, uuid = "$uid-${System.identityHashCode(this)}", url = uid, name = uid))
        }

        suspend fun uuid(uid: String): String = caldavDao.getCalendarByUrl(account, uid)!!.uuid!!

        suspend fun setListOrder(vararg uids: String) {
            uids.forEachIndexed { index, uid -> caldavDao.setOrder(caldavDao.getCalendarByUrl(account, uid)!!.id, index) }
        }

        suspend fun listOrder(): List<String> =
            caldavDao.getCalendarsByAccount(account)
                .filter { it.order != NO_ORDER }
                .sortedBy { it.order }
                .map { it.url!! }

        suspend fun groups(): AccountListGroups = store.get(account)

        suspend fun groupOf(uid: String): String? = groups().groupOf(uuid(uid))?.name

        suspend fun blockNames(): List<String> {
            val value = groups()
            val names = value.groups.associate { groupKey(it.id) to it.name }
            val calendars = caldavDao.getCalendarsByAccount(account)
            val uids = calendars.associate { listKey(it.uuid!!) to it.url!! }
            val ordered = calendars
                .map { LayoutCalendar(it.uuid!!, it.url!!, it.order, it.name.orEmpty()) }
                .inDrawerOrder()
                .map { it.uuid }
            return value.withCompleteOrder(ordered).order.orEmpty().map { names[it] ?: uids[it] ?: it }
        }

        suspend fun syncWith(server: FakeServer) = sync.sync(account, FakeRemote(server))
    }

    private val devices = ArrayList<Device>()

    private suspend fun device(vararg lists: String) = Device().also {
        devices.add(it)
        it.setUp(*lists)
    }

    @After
    fun tearDown() {
        devices.forEach { it.db.close() }
    }

    @Test
    fun accountWithoutLayoutCreatesNothing() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        a.syncWith(server)
        a.syncWith(server)
        assertNull(server.collection)
        assertEquals(0, server.creates)
        assertEquals(2, server.fetches.size) // one cheap list per sync
        assertTrue(a.sync.changedAccounts().isEmpty())
    }

    @Test
    fun groupsCreateTheDocumentAndANewInstallGetsThem() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2", "c3")
        val work = a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.store.createGroup(a.account, "Home", a.uuid("c2"))
        a.store.moveGroup(a.account, work.id, 1) // Home, Work
        assertEquals(setOf(a.account), a.sync.changedAccounts().keys)
        a.syncWith(server)
        assertEquals(1, server.creates)
        assertTrue(a.sync.changedAccounts().isEmpty())

        val b = device("c1", "c2", "c3") // a new install, after its lists arrived
        assertTrue(b.syncWith(server))
        assertEquals("Work", b.groupOf("c1"))
        assertEquals("Home", b.groupOf("c2"))
        assertNull(b.groupOf("c3"))
        assertEquals(a.blockNames(), b.blockNames())
        assertEquals(work.id, b.groups().groups.first { it.name == "Work" }.id)
        // nothing to upload for b: it took the server's layout
        assertEquals(0, server.updates)
        assertTrue(b.sync.changedAccounts().isEmpty())
    }

    @Test
    fun listOrderAloneCreatesTheDocument() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2", "c3")
        a.setListOrder("c3", "c1", "c2")
        a.syncWith(server)
        assertEquals(1, server.creates)
        assertEquals(listOf("c3", "c1", "c2"), server.doc()!!.listOrder)
        assertTrue(server.doc()!!.groups.isEmpty())

        val b = device("c1", "c2", "c3")
        b.syncWith(server)
        assertEquals(listOf("c3", "c1", "c2"), b.listOrder())
    }

    @Test
    fun changesGoBothWays() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2", "c3")
        val work = a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.setListOrder("c1", "c2", "c3")
        a.syncWith(server)
        val b = device("c1", "c2", "c3")
        b.syncWith(server)

        // b reorders the lists, moves c2 into Work and renames it
        b.setListOrder("c2", "c3", "c1")
        b.store.setGroup(b.account, b.uuid("c2"), work.id)
        b.store.renameGroup(b.account, work.id, "Job")
        assertEquals(setOf(b.account), b.sync.changedAccounts().keys)
        b.syncWith(server)
        assertEquals(1, server.updates)

        assertTrue(a.syncWith(server))
        assertEquals(listOf("c2", "c3", "c1"), a.listOrder())
        assertEquals("Job", a.groupOf("c2"))
        assertEquals("Job", a.groupOf("c1"))
        assertTrue(a.sync.changedAccounts().isEmpty())
        // a's next sync: unchanged on the server, one cheap check, no upload
        val fetches = server.fetches.size
        assertFalse(a.syncWith(server))
        assertEquals(fetches + 1, server.fetches.size)
        assertNotNull(server.fetches.last())
        assertEquals(1, server.updates)
    }

    @Test
    fun reorderGroupsAndListsInsideAGroup() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2", "c3", "c4")
        val work = a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.store.setGroup(a.account, a.uuid("c2"), work.id)
        val home = a.store.createGroup(a.account, "Home", a.uuid("c3"))
        a.syncWith(server)
        val b = device("c1", "c2", "c3", "c4")
        b.syncWith(server)
        assertEquals(listOf("Work", "Home", "c4"), b.blockNames())

        // a: Home first, c4 between, and c2 before c1 inside Work
        a.store.setBlockOrder(a.account, listOf(groupKey(home.id), listKey(a.uuid("c4")), groupKey(work.id)))
        a.setListOrder("c2", "c1", "c3", "c4")
        a.syncWith(server)
        b.syncWith(server)
        assertEquals(listOf("Home", "c4", "Work"), b.blockNames())
        assertEquals(listOf("c2", "c1", "c3", "c4"), b.listOrder())
    }

    @Test
    fun simultaneousEditsMerge() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2", "c3")
        val work = a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.syncWith(server)
        val b = device("c1", "c2", "c3")
        b.syncWith(server)

        a.store.createGroup(a.account, "From A", a.uuid("c2"))
        b.store.createGroup(b.account, "From B", b.uuid("c3"))
        b.store.renameGroup(b.account, work.id, "Work B")
        a.syncWith(server)
        b.syncWith(server) // merges a's change
        a.syncWith(server)
        for (device in listOf(a, b)) {
            assertEquals("Work B", device.groupOf("c1"))
            assertEquals("From A", device.groupOf("c2"))
            assertEquals("From B", device.groupOf("c3"))
        }
        assertEquals(a.blockNames(), b.blockNames())
    }

    @Test
    fun conflictOnUploadIsMergedAndRetried() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.syncWith(server)
        val b = device("c1", "c2")
        b.syncWith(server)

        a.store.createGroup(a.account, "Home", a.uuid("c2"))
        // b uploads right after a fetched
        val other = DrawerLayoutDocument.decode(server.content).let { (it as DrawerLayoutDocument.Decoded.Ok).document }
        server.changeAfterFetch = {
            server.content = other.copy(listOrder = listOf("c2", "c1")).encode()
            server.revision++
        }
        a.syncWith(server)
        assertEquals(1, server.updates)
        val doc = server.doc()!!
        assertEquals(listOf("c2", "c1"), doc.listOrder)
        assertEquals(setOf("Work", "Home"), doc.groups.map { it.name }.toSet())
        assertEquals(listOf("c2", "c1"), a.listOrder())
    }

    @Test
    fun groupDeleteReachesTheOtherDevice() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        val work = a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.store.createGroup(a.account, "Home", a.uuid("c2"))
        a.syncWith(server)
        val b = device("c1", "c2")
        b.syncWith(server)
        a.store.deleteGroup(a.account, work.id, listOf(a.uuid("c1"), a.uuid("c2")))
        a.syncWith(server)
        b.syncWith(server)
        assertEquals(listOf("Home"), b.groups().groups.map { it.name })
        assertNull(b.groupOf("c1"))
        assertEquals("Home", b.groupOf("c2"))
    }

    @Test
    fun entriesOfListsNotHereAreKeptAndAppliedOnArrival() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2", "c3")
        val work = a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.store.setGroup(a.account, a.uuid("c3"), work.id)
        a.setListOrder("c3", "c2", "c1")
        a.syncWith(server)
        val b = device("c1", "c2") // c3 not here yet
        b.syncWith(server)
        b.store.createGroup(b.account, "Home", b.uuid("c2"))
        b.syncWith(server)
        val doc = server.doc()!!
        assertEquals(work.id, doc.lists["c3"])
        assertEquals(listOf("c3", "c2", "c1"), doc.listOrder)

        b.addList("c3")
        // arrived: it follows the document, nothing to upload
        val updates = server.updates
        assertTrue(b.syncWith(server))
        assertEquals("Work", b.groupOf("c3"))
        assertEquals(listOf("c3", "c2", "c1"), b.listOrder())
        assertEquals(updates, server.updates)
        assertTrue(b.sync.changedAccounts().isEmpty())
    }

    @Test
    fun newerDocumentIsLeftAlone() = runTest {
        val server = FakeServer().apply {
            collection = "col-x"
            content = """{"v":7,"something":"else"}"""
        }
        val a = device("c1")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.syncWith(server)
        assertEquals("""{"v":7,"something":"else"}""", server.content)
        assertEquals(0, server.updates + server.creates)
        assertEquals("Work", a.groupOf("c1"))
    }

    @Test
    fun errorsNeverEscape() = runTest {
        val server = FakeServer().apply { failWith = java.io.IOException("offline") }
        val a = device("c1")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        assertFalse(a.syncWith(server))
        assertEquals("Work", a.groupOf("c1"))
        // still changed: tried again next time
        server.failWith = null
        a.syncWith(server)
        assertEquals(1, server.creates)
    }

    @Test
    fun disabledDoesNothing() = runTest {
        val server = FakeServer()
        val a = device("c1")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.preferences.set(TasksPreferences.syncListGroups, false)
        a.syncWith(server)
        assertTrue(server.fetches.isEmpty())
        assertTrue(a.sync.changedAccounts().isEmpty())
    }

    @Test
    fun firstSyncOfTwoDevicesWithGroupsOfTheSameName() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.syncWith(server)
        val b = device("c1", "c2")
        val bWork = b.store.createGroup(b.account, "work", b.uuid("c2"))
        b.store.toggleCollapsed(b.account, bWork.id)
        b.syncWith(server)
        assertEquals(1, server.doc()!!.groups.size)
        assertEquals("Work", b.groupOf("c1"))
        assertTrue(b.groups().groups.single().collapsed) // folded state kept here
        a.syncWith(server)
        assertEquals(a.groupOf("c2"), b.groupOf("c2"))
    }

    @Test
    fun restoreCountsAsALocalChange() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.syncWith(server)
        // a restores an old backup: c2 in Old, c1 not in a group; same as a change here
        a.store.update(a.account) { AccountListGroups() }
        a.store.createGroup(a.account, "Old", a.uuid("c2"))
        DrawerLayoutSync.markRestored(a.preferences, a.account)
        assertEquals(setOf(a.account), a.sync.changedAccounts().keys)
        a.syncWith(server)
        assertEquals(listOf("Old"), server.doc()!!.groups.map { it.name })
        assertTrue(a.sync.changedAccounts().isEmpty())
    }

    // Groups that suddenly read as none are not "the user deleted them all".

    @Test
    fun groupsThatAreGoneWithoutADeleteAreNotUploaded() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.syncWith(server)
        val b = device("c1", "c2")
        b.syncWith(server)
        val content = server.content

        // the stored value is gone, not deleted by hand (a bad read written back, a wiped file)
        a.preferences.updateString(stringPreferencesKey(ListGroupStore.PREFIX + a.account)) { "" }
        assertTrue(a.groups().groups.isEmpty())
        assertEquals(setOf(a.account), a.sync.changedAccounts().keys) // a sync soon brings them back
        assertTrue(a.syncWith(server))
        assertEquals(content, server.content)
        assertEquals(0, server.updates)
        assertEquals("Work", a.groupOf("c1"))
        assertTrue(a.sync.changedAccounts().isEmpty())
        b.syncWith(server)
        assertEquals("Work", b.groupOf("c1"))
    }

    @Test
    fun groupsThatAreGoneComeBackAlsoWhenTheServerDidNotChange() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.syncWith(server)
        a.syncWith(server) // stoken: Unchanged from here on
        a.preferences.updateString(stringPreferencesKey(ListGroupStore.PREFIX + a.account)) { "" }
        a.syncWith(server)
        assertEquals("Work", a.groupOf("c1"))
        assertEquals(null, server.fetches.last()) // fetched in full, not with the stoken
        assertEquals(0, server.updates)
    }

    @Test
    fun deletingAllGroupsByHandStillSyncs() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        val work = a.store.createGroup(a.account, "Work", a.uuid("c1"))
        val home = a.store.createGroup(a.account, "Home", a.uuid("c2"))
        a.syncWith(server)
        val b = device("c1", "c2")
        b.syncWith(server)
        assertEquals("Home", b.groupOf("c2"))

        a.store.deleteGroup(a.account, work.id)
        a.store.deleteGroup(a.account, home.id)
        assertEquals(setOf(a.account), a.sync.changedAccounts().keys)
        a.syncWith(server)
        assertTrue(server.doc()!!.groups.isEmpty())
        assertTrue(b.syncWith(server))
        assertTrue(b.groups().groups.isEmpty())
        // b took the deletion: a later sync of b does not bring the groups back either
        b.syncWith(server)
        assertTrue(server.doc()!!.groups.isEmpty())
        assertTrue(b.groups().groups.isEmpty())
    }

    @Test
    fun aRestoreWithoutGroupsDoesNotDeleteTheServersGroups() = runTest {
        val server = FakeServer()
        val a = device("c1", "c2")
        a.store.createGroup(a.account, "Work", a.uuid("c1"))
        a.syncWith(server)
        a.preferences.updateString(stringPreferencesKey(ListGroupStore.PREFIX + a.account)) { "" }
        DrawerLayoutSync.markRestored(a.preferences, a.account)
        a.syncWith(server)
        assertEquals(1, server.doc()!!.groups.size)
        assertEquals("Work", a.groupOf("c1"))
    }
}
