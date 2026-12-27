package org.tasks.preferences

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.tasks.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LegacyLookAndFeelTest {
    private val preferences = Preferences(ApplicationProvider.getApplicationContext(), "legacy-look-and-feel-test")

    @Test
    fun theLastViewedListIsTheOneTheClassicInterfaceSaved() = runTest {
        preferences.setString(R.string.p_last_viewed_list, "saved by the classic interface")

        assertEquals("saved by the classic interface", preferences.lastViewedList())
    }

    @Test
    fun theNewInterfaceSavesTheLastViewedListWhereTheClassicOneReadsIt() = runTest {
        preferences.setLastViewedList("saved by the new interface")

        assertEquals("saved by the new interface", preferences.getStringValue(R.string.p_last_viewed_list))
    }

    @Test
    fun noLastViewedListByDefault() = runTest {
        assertNull(preferences.lastViewedList())
    }

    @Test
    fun lookAndFeelStartsWithTheStoredTheme() = runTest {
        preferences.setInt(R.string.p_theme, 2)

        assertEquals(2, preferences.lookAndFeelChanges().first().theme)
    }

    @Test
    fun lookAndFeelFollowsThemeChanges() = runTest(UnconfinedTestDispatcher()) {
        preferences.setInt(R.string.p_theme, 1)
        val themes = mutableListOf<Int>()
        val collecting = launch {
            preferences.lookAndFeelChanges().take(2).toList().mapTo(themes) { it.theme }
        }

        preferences.setInt(R.string.p_theme, 3)
        shadowOf(Looper.getMainLooper()).idle()
        collecting.join()

        assertEquals(listOf(1, 3), themes)
    }

    @Test
    fun lookAndFeelFollowsMarkdownChanges() = runTest(UnconfinedTestDispatcher()) {
        preferences.setMarkdown(true)
        val markdown = mutableListOf<Boolean>()
        val collecting = launch {
            preferences.lookAndFeelChanges().take(2).toList().mapTo(markdown) { it.markdown }
        }

        preferences.setMarkdown(false)
        shadowOf(Looper.getMainLooper()).idle()
        collecting.join()

        assertEquals(listOf(true, false), markdown)
    }
}
