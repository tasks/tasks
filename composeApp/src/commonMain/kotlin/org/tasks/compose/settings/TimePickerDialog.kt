package org.tasks.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.ok

data class TimePickerState(
    val hour: Int = 0,
    val minute: Int = 0,
    val showHourPicker: Boolean = false,
    val showMinutePicker: Boolean = false,
)

data class TimePickerActions(
    val onHourClick: () -> Unit = {},
    val onMinuteClick: () -> Unit = {},
    val onHourSelected: (Int) -> Unit = {},
    val onMinuteSelected: (Int) -> Unit = {},
    val onHourDismiss: () -> Unit = {},
    val onMinuteDismiss: () -> Unit = {},
    val onDismiss: () -> Unit = {},
    val onConfirm: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    initialTimeMillis: Int,
    onTimeSelected: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val totalSeconds = initialTimeMillis / 1000
    var state by remember {
        mutableStateOf(
            TimePickerState(
                hour = (totalSeconds / 3600) % 24,
                minute = (totalSeconds % 3600) / 60,
            ),
        )
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        TimePickerDialogContent(
            state = state,
            actions = TimePickerActions(
                onHourClick = { state = state.copy(showHourPicker = true) },
                onMinuteClick = { state = state.copy(showMinutePicker = true) },
                onHourSelected = { state = state.copy(hour = it, showHourPicker = false) },
                onMinuteSelected = { state = state.copy(minute = it, showMinutePicker = false) },
                onHourDismiss = { state = state.copy(showHourPicker = false) },
                onMinuteDismiss = { state = state.copy(showMinutePicker = false) },
                onDismiss = onDismiss,
                onConfirm = { onTimeSelected((state.hour * 3600 + state.minute * 60) * 1000) },
            ),
        )
    }
}

@Composable
private fun TimePickerDialogContent(
    state: TimePickerState,
    actions: TimePickerActions,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            Text(
                text = "Select Time",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            TimeSelectorRow(state = state, actions = actions)
            DialogActionsRow(onDismiss = actions.onDismiss, onConfirm = actions.onConfirm)
        }
    }
}

@Composable
private fun TimeSelectorRow(
    state: TimePickerState,
    actions: TimePickerActions,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 24.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button(onClick = actions.onHourClick) { Text(if (state.hour < 10) "0${state.hour}" else "${state.hour}") }
            Text(":", Modifier.padding(top = 8.dp))
            Button(onClick = actions.onMinuteClick) { Text(if (state.minute < 10) "0${state.minute}" else "${state.minute}") }
        }
        if (state.showHourPicker) {
            SimpleNumberPicker(
                title = "Hour",
                range = 0..23,
                initialValue = state.hour,
                onValueSelected = actions.onHourSelected,
                onDismiss = actions.onHourDismiss,
            )
        }
        if (state.showMinutePicker) {
            SimpleNumberPicker(
                title = "Minute",
                range = 0..59,
                initialValue = state.minute,
                onValueSelected = actions.onMinuteSelected,
                onDismiss = actions.onMinuteDismiss,
            )
        }
    }
}

@Composable
private fun DialogActionsRow(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        TextButton(onClick = onDismiss) { Text("Cancel") }
        TextButton(onClick = onConfirm) { Text(stringResource(Res.string.ok)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimpleNumberPicker(
    title: String,
    range: IntRange,
    initialValue: Int,
    onValueSelected: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                Column(
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    range.forEach { value ->
                        Button(
                            onClick = { onValueSelected(value) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (value < 10) "0$value" else "$value")
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            }
        }
    }
}