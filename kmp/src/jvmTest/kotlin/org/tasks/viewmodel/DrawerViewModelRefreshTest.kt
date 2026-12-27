package org.tasks.viewmodel

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.tasks.InMemoryDataStore
import org.tasks.MainDispatcherRule
import org.tasks.compose.drawer.DrawerConfiguration
import org.tasks.compose.drawer.DrawerItem
import org.tasks.data.db.Database
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_ETEBASE
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.FilterProvider
import org.tasks.filters.ListGroupStore
import org.tasks.preferences.TasksPreferences
import kotlin.random.Random
import kotlin.test.assertEquals

/** Drawer refreshes run one at a time, so an older one never shows after a newer one. */
class DrawerViewModelRefreshTest {
    @get:Rule val main = MainDispatcherRule()

    private val db = Room.inMemoryDatabaseBuilder<Database>()
        .setDriver(BundledSQLiteDriver())
        .addCallback(Database.CALLBACK)
        .build()

    @After
    fun tearDown() = db.close()

    /** Reads that take a while, each a different time: refreshes running at once end in any order. */
    private class SlowReads : DataStore<Preferences> {
        private val delegate = InMemoryDataStore()
        override val data: Flow<Preferences> = delegate.data.onEach { delay(Random.nextLong(0, 4)) }
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = delegate.updateData(transform)
    }

    @Test
    fun theLastRefreshShowsTheLastName() = runBlocking {
        val preferences = TasksPreferences(SlowReads())
        val dao = db.caldavDao()
        dao.insert(CaldavAccount(uuid = "acc", accountType = TYPE_ETEBASE, name = "Account", lastSync = 1))
        dao.insert(CaldavCalendar(account = "acc", uuid = "l1", url = "c1", name = "List"))
        val store = ListGroupStore(preferences)
        val group = store.createGroup("acc", "name 0", "l1")
        val provider = FilterProvider(
            filterDao = db.filterDao(),
            tagDataDao = db.tagDataDao(),
            caldavDao = dao,
            configuration = object : DrawerConfiguration {
                override val filtersEnabled = false
                override val tagsEnabled = false
                override val placesEnabled = false
            },
            locationDao = db.locationDao(),
            taskDao = db.taskDao(),
            tasksPreferences = preferences,
            purchaseState = FakePurchaseState(),
        )
        val viewModel = DrawerViewModel(provider, db.taskDao(), dao, preferences, FakePurchaseState())
        repeat(5) { round ->
            for (i in 1..30) {
                store.renameGroup("acc", group.id, "name $round.$i")
                viewModel.updateFilters()
            }
            val last = "name $round.30"
            withTimeout(10_000) {
                while (viewModel.state.value.drawerItems.filterIsInstance<DrawerItem.Group>().singleOrNull()?.title != last) delay(5)
            }
            // and it stays so: nothing older comes after it
            delay(300)
            assertEquals(last, viewModel.state.value.drawerItems.filterIsInstance<DrawerItem.Group>().single().title)
        }
    }
}

class SerialRefreshTest {
    @Test
    fun aSlowOlderRefreshDoesNotOverwriteANewerOne() = runBlocking {
        val refreshes = SerialRefresh()
        var shown = "nothing"
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val first = refreshes.request()
        val slow = launch(kotlinx.coroutines.Dispatchers.Default) {
            refreshes.run(first) {
                val value = "old" // read before the change
                release.await()
                shown = value
            }
        }
        delay(50) // the first one is under way
        val second = refreshes.request()
        val fast = launch(kotlinx.coroutines.Dispatchers.Default) { refreshes.run(second) { shown = "new" } }
        delay(50)
        assertEquals("nothing", shown) // waits for the first one
        release.complete(Unit)
        slow.join(); fast.join()
        assertEquals("new", shown)
    }

    @Test
    fun aRefreshWithANewerOneWaitingIsSkipped() = runBlocking {
        val refreshes = SerialRefresh()
        val ran = ArrayList<Int>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val first = refreshes.request()
        val jobs = mutableListOf(launch(kotlinx.coroutines.Dispatchers.Default) { refreshes.run(first) { release.await(); ran.add(1) } })
        delay(50)
        val two = refreshes.request()
        val three = refreshes.request()
        jobs += launch(kotlinx.coroutines.Dispatchers.Default) { refreshes.run(two) { ran.add(2) } }
        jobs += launch(kotlinx.coroutines.Dispatchers.Default) { refreshes.run(three) { ran.add(3) } }
        release.complete(Unit)
        jobs.forEach { it.join() }
        assertEquals(listOf(1, 3), ran)
    }
}
