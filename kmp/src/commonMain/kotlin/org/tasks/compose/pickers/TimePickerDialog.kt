package org.tasks.compose.pickers

import org.tasks.themes.TasksIcons
import org.tasks.compose.components.SymbolIcon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimeInputDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.TimePickerLayoutType
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.PlatformBackHandler
import org.tasks.compose.TasksBasicAlertDialog
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.cancel
import tasks.kmp.generated.resources.ok

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    state: TimePickerState,
    initialDisplayMode: DisplayMode,
    setDisplayMode: (DisplayMode) -> Unit,
    selected: (Int) -> Unit,
    dismiss: () -> Unit,
) {
    PlatformBackHandler(enabled = true, onBack = dismiss)
    var displayMode by remember { mutableStateOf(initialDisplayMode) }
    val containerSize = LocalWindowInfo.current.containerSize
    val layoutType = if (containerSize.height < containerSize.width) {
        TimePickerLayoutType.Horizontal
    } else {
        TimePickerLayoutType.Vertical
    }
    TasksBasicAlertDialog(
        onDismissRequest = { dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = layoutType == TimePickerLayoutType.Vertical)
    ) {
        Surface(
            shape = RoundedCornerShape(28.0.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(verticalArrangement = Arrangement.SpaceBetween) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 32.dp)
                        .weight(1f, fill = false),
                    contentAlignment = Alignment.Center,
                ) {
                    if (displayMode == DisplayMode.Input) {
                        TimeInput(
                            state = state,
                            colors = TimeInputDefaults.colors(
                                timeTextFieldColors = TimeInputDefaults.colors().timeTextFieldColors.copy(
                                    focusedContainerColor = MaterialTheme.colorScheme.primary,
                                    focusedTextColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ),
                        )
                    } else {
                        TimePicker(
                            state = state,
                            layoutType = layoutType,
                            colors = TimePickerDefaults.colors(
                                timeSelectorSelectedContainerColor = MaterialTheme.colorScheme.primary,
                                timeSelectorSelectedContentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .padding(start = 6.dp, bottom = 8.dp, end = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                displayMode = if (displayMode == DisplayMode.Input) {
                                    DisplayMode.Picker
                                } else {
                                    DisplayMode.Input
                                }
                                setDisplayMode(displayMode)
                            },
                        ) {
                            SymbolIcon(
                                name = if (displayMode == DisplayMode.Input) {
                                    TasksIcons.SCHEDULE
                                } else {
                                    TasksIcons.KEYBOARD
                                },
                                contentDescription = null
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = dismiss) {
                            Text(text = stringResource(Res.string.cancel))
                        }
                        TextButton(
                            onClick = {
                                selected(state.hour * 60 * 60_000 + state.minute * 60_000)
                                dismiss()
                            }
                        ) {
                            Text(text = stringResource(Res.string.ok))
                        }
                    }
                }
            }
        }
    }
}
