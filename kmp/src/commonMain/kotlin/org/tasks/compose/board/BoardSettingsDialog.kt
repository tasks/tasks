package org.tasks.compose.board

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.stringResource
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.board_font
import tasks.kmp.generated.resources.board_note_size
import tasks.kmp.generated.resources.board_settings
import tasks.kmp.generated.resources.board_settings_preview
import tasks.kmp.generated.resources.board_text_size
import tasks.kmp.generated.resources.done
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoardSettingsContent(
    settings: BoardSettings,
    onChange: (update: (BoardSettings) -> BoardSettings) -> Unit,
    onDone: () -> Unit,
    width: Dp,
    maxHeight: Dp,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(width)
            .heightIn(max = maxHeight),
    ) {
        Column {
            Column(
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp),
            ) {
                Text(
                    text = stringResource(Res.string.board_settings),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = STICKY_HEIGHT * BoardSize.LARGER.scale),
                ) {
                    StickyNotePreview(
                        title = stringResource(Res.string.board_settings_preview),
                        settings = settings,
                        width = PREVIEW_WIDTH,
                    )
                }
                Section(stringResource(Res.string.board_font)) {
                    val sources = boardFontSources()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val choices = remember(sources) { boardFontChoices(sources) }
                        choices
                            .forEach { font ->
                                FilterChip(
                                    selected = font == settings.font ||
                                        (font == BoardFont.SYSTEM && settings.font !in choices),
                                    onClick = { onChange { it.copy(font = font) } },
                                    label = {
                                        Text(
                                            text = font.displayName ?: stringResource(font.titleRes!!),
                                            fontFamily = font.family,
                                            fontSize = 18.sp,
                                        )
                                    },
                                )
                            }
                    }
                }
                SizeSlider(
                    title = stringResource(Res.string.board_text_size),
                    size = settings.textSize,
                    onChange = { size -> onChange { it.copy(textSize = size) } },
                )
                SizeSlider(
                    title = stringResource(Res.string.board_note_size),
                    size = settings.noteSize,
                    onChange = { size -> onChange { it.copy(noteSize = size) } },
                )
            }
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(onClick = onDone) {
                    Text(stringResource(Res.string.done))
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Composable
private fun SizeSlider(title: String, size: BoardSize, onChange: (BoardSize) -> Unit) {
    Section(title) {
        Column {
            val label = stringResource(size.title)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
            )
            Slider(
                modifier = Modifier.semantics {
                    contentDescription = title
                    stateDescription = label
                },
                value = size.ordinal.toFloat(),
                onValueChange = { value ->
                    val step = BoardSize.entries[value.roundToInt().coerceIn(0, BoardSize.entries.lastIndex)]
                    if (step != size) onChange(step)
                },
                valueRange = 0f..BoardSize.entries.lastIndex.toFloat(),
                steps = BoardSize.entries.size - 2,
            )
        }
    }
}

private val PREVIEW_WIDTH = 220.dp
