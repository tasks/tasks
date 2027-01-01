package org.tasks.preferences

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.InMemoryDataStore

class DataStoreQueryPreferencesTest {
    private val tasksPreferences = TasksPreferences(InMemoryDataStore())

    @Test
    fun showsUnstartedAndCompletedUntilSwitchedOff() {
        val preferences = DataStoreQueryPreferences(tasksPreferences)
        assertTrue(preferences.showHidden)
        assertTrue(preferences.showCompleted)

        preferences.showHidden = false
        preferences.showCompleted = false

        val reloaded = DataStoreQueryPreferences(tasksPreferences)
        assertFalse(reloaded.showHidden)
        assertFalse(reloaded.showCompleted)
    }
}
