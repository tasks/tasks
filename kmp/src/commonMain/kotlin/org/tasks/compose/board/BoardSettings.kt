package org.tasks.compose.board

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.tasks.preferences.TasksPreferences
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.board_font_handwriting
import tasks.kmp.generated.resources.board_font_system
import tasks.kmp.generated.resources.board_size_large
import tasks.kmp.generated.resources.board_size_larger
import tasks.kmp.generated.resources.board_size_regular
import tasks.kmp.generated.resources.board_size_small
import tasks.kmp.generated.resources.board_size_smaller

enum class BoardFont(
    val googleFont: String? = null,
    val titleRes: StringResource? = null,
    private val systemFamily: FontFamily = FontFamily.SansSerif,
    val installedNames: List<String> = emptyList(),
) {
    HANDWRITING(titleRes = Res.string.board_font_handwriting, systemFamily = FontFamily.Cursive),
    CAVEAT(googleFont = "Caveat"),
    PATRICK_HAND(googleFont = "Patrick Hand"),
    PERMANENT_MARKER(googleFont = "Permanent Marker"),
    INDIE_FLOWER(googleFont = "Indie Flower"),
    KALAM(googleFont = "Kalam"),
    ARCHITECTS_DAUGHTER(googleFont = "Architects Daughter"),
    GOCHI_HAND(googleFont = "Gochi Hand"),
    SHADOWS_INTO_LIGHT(googleFont = "Shadows Into Light"),
    GLORIA_HALLELUJAH(googleFont = "Gloria Hallelujah"),
    COMING_SOON(googleFont = "Coming Soon", installedNames = listOf("Coming Soon", "casual")),
    COMIC_NEUE(googleFont = "Comic Neue", installedNames = listOf("Comic Neue")),
    COMIC_SANS(installedNames = listOf("Comic Sans MS")),
    CHALKBOARD(installedNames = listOf("Chalkboard SE", "Chalkboard")),
    MARKER_FELT(installedNames = listOf("Marker Felt")),
    NOTEWORTHY(installedNames = listOf("Noteworthy")),
    BRADLEY_HAND(installedNames = listOf("Bradley Hand")),
    SEGOE_PRINT(installedNames = listOf("Segoe Print")),
    SEGOE_SCRIPT(installedNames = listOf("Segoe Script")),
    INK_FREE(installedNames = listOf("Ink Free")),
    SPECIAL_ELITE(googleFont = "Special Elite"),
    COURIER_PRIME(googleFont = "Courier Prime", installedNames = listOf("Courier Prime")),
    CUTIVE_MONO(googleFont = "Cutive Mono", installedNames = listOf("Cutive Mono", "serif-monospace")),
    AMERICAN_TYPEWRITER(installedNames = listOf("American Typewriter")),
    COURIER_NEW(installedNames = listOf("Courier New", "Courier")),
    SYSTEM(titleRes = Res.string.board_font_system),
    ;

    val displayName: String?
        get() = googleFont ?: installedNames.firstOrNull()

    private val installedFamily: FontFamily? by lazy {
        installedNames.takeIf { it.isNotEmpty() }?.let { installedFontFamily(it) }
    }

    val installed: Boolean
        get() = installedFamily != null

    val family: FontFamily by lazy {
        installedFamily ?: googleFont?.let { googleFontFamily(it) } ?: systemFamily
    }
}

data class BoardFontSources(
    val googleFonts: Boolean,
    val installedFonts: Boolean,
)

internal fun boardFontChoices(
    sources: BoardFontSources,
    installed: (BoardFont) -> Boolean = { it.installed },
): List<BoardFont> =
    BoardFont.entries.filter { font ->
        val google = font.googleFont != null
        val local = font.installedNames.isNotEmpty()
        when {
            !google && !local -> true
            google && sources.googleFonts -> true
            else -> local && sources.installedFonts && installed(font)
        }
    }

enum class BoardSize(val scale: Float, val title: StringResource) {
    SMALLER(0.8f, Res.string.board_size_smaller),
    SMALL(0.9f, Res.string.board_size_small),
    REGULAR(1f, Res.string.board_size_regular),
    LARGE(1.15f, Res.string.board_size_large),
    LARGER(1.3f, Res.string.board_size_larger),
}

data class BoardSettings(
    val font: BoardFont = BoardFont.SYSTEM,
    val textSize: BoardSize = BoardSize.REGULAR,
    val noteSize: BoardSize = BoardSize.REGULAR,
)

private val boardFont = stringPreferencesKey("board_font")
private val boardTextSize = intPreferencesKey("board_text_size")
private val boardNoteSize = intPreferencesKey("board_note_size")

private fun BoardSize.offset() = ordinal - BoardSize.REGULAR.ordinal

private fun boardSize(offset: Int) =
    BoardSize.entries.getOrNull(offset + BoardSize.REGULAR.ordinal) ?: BoardSize.REGULAR

fun TasksPreferences.boardSettings(): Flow<BoardSettings> =
    combine(
        flow(boardFont, BoardFont.SYSTEM.name),
        flow(boardTextSize, 0),
        flow(boardNoteSize, 0),
    ) { font, text, note ->
        BoardSettings(
            font = BoardFont.entries.firstOrNull { it.name == font } ?: BoardFont.SYSTEM,
            textSize = boardSize(text),
            noteSize = boardSize(note),
        )
    }
        .catch {
            Logger.e(it) { "Failed to read board settings" }
            emit(BoardSettings())
        }

private suspend fun TasksPreferences.updateBoardSettings(old: BoardSettings?, new: BoardSettings) {
    if (new.font != old?.font) set(boardFont, new.font.name)
    if (new.textSize != old?.textSize) set(boardTextSize, new.textSize.offset())
    if (new.noteSize != old?.noteSize) set(boardNoteSize, new.noteSize.offset())
}

class BoardSettingsState(
    val settings: BoardSettings?,
    val onChange: (update: (BoardSettings) -> BoardSettings) -> Unit,
)

@Composable
fun rememberBoardSettings(preferences: TasksPreferences): BoardSettingsState {
    var stored by remember { mutableStateOf<BoardSettings?>(null) }
    var pending by remember { mutableStateOf<BoardSettings?>(null) }
    var writes by remember { mutableIntStateOf(0) }
    LaunchedEffect(preferences) {
        preferences.boardSettings().collect { stored = it }
    }
    val scope = rememberCoroutineScope()
    return BoardSettingsState(pending ?: stored) { update ->
        val current = pending ?: stored ?: return@BoardSettingsState
        val updated = update(current)
        if (updated == current) return@BoardSettingsState
        pending = updated
        writes++
        scope.launch {
            try {
                preferences.updateBoardSettings(current, updated)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(e) { "Failed to save board settings" }
            }
            writes--
            if (writes == 0) {
                stored = preferences.boardSettings().first()
                pending = null
            }
        }
    }
}
