package org.tasks.di

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.preferences.PreferencesSnapshot
import org.tasks.preferences.TasksPreferences

class LookAndFeelDefaultsTest {
    @Test
    fun markdownIsOnUntilTurnedOff() {
        assertTrue(PreferencesSnapshot(emptyPreferences()).lookAndFeelSettings().markdown)
    }

    @Test
    fun turningMarkdownOffSticks() {
        val snapshot = PreferencesSnapshot(preferencesOf(TasksPreferences.markdown to false))

        assertFalse(snapshot.lookAndFeelSettings().markdown)
    }
}
