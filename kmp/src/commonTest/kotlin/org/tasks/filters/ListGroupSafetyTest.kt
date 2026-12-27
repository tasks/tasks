package org.tasks.filters

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.tasks.InMemoryDataStore
import org.tasks.preferences.TasksPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A wrong read of the list groups must never delete them. */
class ListGroupSafetyTest {

    /** [InMemoryDataStore] whose next [emptyReads] reads give no preferences at all, as the bad file read did. */
    private class FlakyDataStore : DataStore<Preferences> {
        val delegate = InMemoryDataStore()
        var emptyReads = 0
        override val data: Flow<Preferences> = flow {
            if (emptyReads > 0) {
                emptyReads--
                emit(emptyPreferences())
            } else {
                delegate.data.collect { emit(it) }
            }
        }
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = delegate.updateData(transform)
    }

    private val key = stringPreferencesKey(ListGroupStore.PREFIX + "acc")

    @Test
    fun aGroupsWrongEmptyReadIsReadAgain() = runTest {
        val dataStore = FlakyDataStore()
        val store = ListGroupStore(TasksPreferences(dataStore))
        val work = store.createGroup("acc", "Work", "a")
        assertEquals(listOf(work), store.get("acc").groups)

        dataStore.emptyReads = 1
        assertEquals(listOf(work), store.get("acc").groups)
        assertEquals(0, dataStore.emptyReads)
    }

    @Test
    fun noGroupsBeforeIsNotReadAgain() = runTest {
        val dataStore = FlakyDataStore()
        val store = ListGroupStore(TasksPreferences(dataStore))
        assertTrue(store.get("acc").groups.isEmpty())
        dataStore.emptyReads = 1
        assertTrue(store.get("acc").groups.isEmpty())
        assertEquals(0, dataStore.emptyReads)
    }

    @Test
    fun theStoresOfOnePreferencesShareWhatTheySaw() = runTest {
        val dataStore = FlakyDataStore()
        val preferences = TasksPreferences(dataStore)
        val work = ListGroupStore(preferences).createGroup("acc", "Work", "a")
        dataStore.emptyReads = 2
        assertEquals(listOf(work), ListGroupStore(preferences).get("acc").groups)
    }

    @Test
    fun anUnreadableValueIsNotOverwritten() = runTest {
        val preferences = TasksPreferences(InMemoryDataStore())
        val store = ListGroupStore(preferences)
        preferences.set(key, "{not json")
        store.createGroup("acc", "Work", "a")
        store.setGroup("acc", "b", "g1")
        store.prune(mapOf("acc" to listOf("a", "b")))
        assertEquals("{not json", preferences.get(key, ""))
    }

    @Test
    fun deletingTheLastGroupMarksItCleared() = runTest {
        val preferences = TasksPreferences(InMemoryDataStore())
        val store = ListGroupStore(preferences)
        val work = store.createGroup("acc", "Work", "a")
        assertFalse(store.get("acc").cleared)
        store.deleteGroup("acc", work.id)
        val value = store.get("acc")
        assertTrue(value.groups.isEmpty())
        assertTrue(value.cleared)
        // stays cleared through other changes without groups, not after a new group
        store.prune(mapOf("acc" to listOf("a")))
        assertTrue(store.get("acc").cleared)
        store.createGroup("acc", "Home")
        assertFalse(store.get("acc").cleared)
        // a cleared account is not in the backup
        store.deleteGroup("acc", store.get("acc").groups.single().id)
        assertEquals(emptyMap(), store.all())
    }

    @Test
    fun pruneKeepsAnAccountThatIsMissingForAMoment() = runTest {
        val preferences = TasksPreferences(InMemoryDataStore())
        var time = 0L
        val store = ListGroupStore(preferences) { time }
        val work = store.createGroup("acc", "Work", "a")
        store.setGroup("acc", "b", work.id)

        // the drawer listed no accounts at all, or not this one
        store.prune(emptyMap())
        time += ListGroupStore.MISSING_GRACE_MS - 1
        store.prune(mapOf("other" to listOf("x")))
        assertEquals(mapOf("a" to work.id, "b" to work.id), store.get("acc").lists)

        // back: the clock starts again when it goes missing the next time
        store.prune(mapOf("acc" to listOf("a", "b")))
        time += 1
        store.prune(emptyMap())
        time += ListGroupStore.MISSING_GRACE_MS - 1
        store.prune(emptyMap())
        assertEquals(listOf(work), store.get("acc").groups)
    }

    @Test
    fun pruneKeepsListsThatAreMissingForAMoment() = runTest {
        val preferences = TasksPreferences(InMemoryDataStore())
        var time = 0L
        val store = ListGroupStore(preferences) { time }
        val work = store.createGroup("acc", "Work", "a")
        store.setGroup("acc", "b", work.id)
        store.prune(mapOf("acc" to listOf("a", "b", "c")))
        val order = store.get("acc").order

        // the account's lists were not there for one refresh (none, or only some)
        store.prune(mapOf("acc" to emptyList()))
        store.prune(mapOf("acc" to listOf("c")))
        time += ListGroupStore.MISSING_GRACE_MS / 2
        store.prune(mapOf("acc" to listOf("a", "b", "c")))
        assertEquals(mapOf("a" to work.id, "b" to work.id), store.get("acc").lists)
        assertEquals(order, store.get("acc").order)
        assertEquals(listOf(work), store.get("acc").groups)

        // really gone: forgotten after the grace time
        store.prune(mapOf("acc" to listOf("a", "c")))
        time += ListGroupStore.MISSING_GRACE_MS
        store.prune(mapOf("acc" to listOf("a", "c")))
        assertEquals(mapOf("a" to work.id), store.get("acc").lists)
    }
}
