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
    val googleFont: String?,
    val titleRes: StringResource?,
    private val systemFamily: FontFamily,
) {
    HANDWRITING(Res.string.board_font_handwriting, FontFamily.Cursive),
    CAVEAT("Caveat"),
    PATRICK_HAND("Patrick Hand"),
    PERMANENT_MARKER("Permanent Marker"),
    INDIE_FLOWER("Indie Flower"),
    KALAM("Kalam"),
    ARCHITECTS_DAUGHTER("Architects Daughter"),
    GOCHI_HAND("Gochi Hand"),
    SHADOWS_INTO_LIGHT("Shadows Into Light"),
    GLORIA_HALLELUJAH("Gloria Hallelujah"),
    SYSTEM(Res.string.board_font_system, FontFamily.SansSerif),
    ;

    constructor(googleFont: String) : this(googleFont, null, FontFamily.SansSerif)

    constructor(titleRes: StringResource, systemFamily: FontFamily) : this(null, titleRes, systemFamily)

    val family: FontFamily by lazy {
        googleFont?.let { googleFontFamily(it) } ?: systemFamily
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
    val font: BoardFont = BoardFont.HANDWRITING,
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
        flow(boardFont, BoardFont.HANDWRITING.name),
        flow(boardTextSize, 0),
        flow(boardNoteSize, 0),
    ) { font, text, note ->
        BoardSettings(
            font = BoardFont.entries.firstOrNull { it.name == font } ?: BoardFont.HANDWRITING,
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
