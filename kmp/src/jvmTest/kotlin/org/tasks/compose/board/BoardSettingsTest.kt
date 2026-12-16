package org.tasks.compose.board

import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.InMemoryDataStore
import org.tasks.preferences.TasksPreferences

class BoardSettingsTest {
    private val preferences = TasksPreferences(InMemoryDataStore())

    @Test
    fun aFirstLaunchUsesTheSystemFont() = runBlocking {
        assertEquals(BoardFont.SYSTEM, preferences.boardSettings().first().font)
    }

    @Test
    fun anUnknownFontFallsBackToTheSystemFont() = runBlocking {
        preferences.set(stringPreferencesKey("board_font"), "NO_SUCH_FONT")

        assertEquals(BoardFont.SYSTEM, preferences.boardSettings().first().font)
    }

    @Test
    fun withoutGoogleFontsTheInstalledFontsAreOffered() {
        val choices = boardFontChoices(installedOnly) { it == BoardFont.AMERICAN_TYPEWRITER }

        assertEquals(
            listOf(BoardFont.HANDWRITING, BoardFont.AMERICAN_TYPEWRITER, BoardFont.SYSTEM),
            choices,
        )
    }

    @Test
    fun aGoogleFontThatIsAlsoInstalledIsOfferedWithoutGoogleFonts() {
        val choices = boardFontChoices(installedOnly) { it == BoardFont.CUTIVE_MONO }

        assertEquals(listOf(BoardFont.HANDWRITING, BoardFont.CUTIVE_MONO, BoardFont.SYSTEM), choices)
    }

    @Test
    fun androidWithGoogleFontsDoesNotOfferInstalledFonts() {
        val choices = boardFontChoices(BoardFontSources(googleFonts = true, installedFonts = false)) { true }

        assertTrue(BoardFont.CAVEAT in choices)
        assertTrue(BoardFont.SPECIAL_ELITE in choices)
        assertFalse(BoardFont.AMERICAN_TYPEWRITER in choices)
    }

    @Test
    fun desktopOffersOnlyTheBundledFonts() {
        val choices = boardFontChoices(BoardFontSources(googleFonts = true, installedFonts = false))

        assertFalse(BoardFont.entries.any { it.installed })
        assertTrue(BoardFont.CAVEAT in choices)
        assertTrue(BoardFont.SPECIAL_ELITE in choices)
        assertFalse(BoardFont.MARKER_FELT in choices)
    }

    @Test
    fun fontsThatAreNotInstalledAreNotOffered() {
        assertEquals(
            listOf(BoardFont.HANDWRITING, BoardFont.SYSTEM),
            boardFontChoices(installedOnly) { false },
        )
    }

    @Test
    fun everyGoogleFontIsBundledOnDesktop() {
        BoardFont.entries.mapNotNull { it.googleFont }.forEach { name ->
            val files = bundledFontFiles(name)
            assertNotNull(name, files)
            files!!.forEach { file ->
                assertNotNull(file, javaClass.classLoader.getResource(file))
            }
        }
    }

    private val installedOnly = BoardFontSources(googleFonts = false, installedFonts = true)
}
