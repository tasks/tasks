package org.tasks.compose.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.tasks.compose.components.SymbolIcon
import org.tasks.themes.TasksIcons

private const val DEFAULT_MORNING = "09:00"
private const val DEFAULT_AFTERNOON = "14:00"
private const val DEFAULT_EVENING = "18:00"
private const val DEFAULT_NIGHT = "21:00"

data class DateAndTimeScreenState(
    val fullDateEnabled: Boolean = false,
    val morningSummary: String = DEFAULT_MORNING,
    val afternoonSummary: String = DEFAULT_AFTERNOON,
    val eveningSummary: String = DEFAULT_EVENING,
    val nightSummary: String = DEFAULT_NIGHT,
    val autoDismissListEnabled: Boolean = false,
    val autoDismissEditEnabled: Boolean = false,
    val autoDismissWidgetEnabled: Boolean = false,
    val showAutoDismissInfo: Boolean = false,
)

data class DateAndTimeScreenCallbacks(
    val onFullDate: (Boolean) -> Unit = {},
    val onMorning: (Int) -> Unit = {},
    val onAfternoon: (Int) -> Unit = {},
    val onEvening: (Int) -> Unit = {},
    val onNight: (Int) -> Unit = {},
    val onAutoDismissInfo: () -> Unit = {},
    val onAutoDismissList: (Boolean) -> Unit = {},
    val onAutoDismissEdit: (Boolean) -> Unit = {},
    val onAutoDismissWidget: (Boolean) -> Unit = {},
    val onNavigateBack: () -> Unit = {},
    val onDismissAutoDismissInfo: () -> Unit = {},
)

data class TimeShortcutsState(
    val morningSummary: String = DEFAULT_MORNING,
    val afternoonSummary: String = DEFAULT_AFTERNOON,
    val eveningSummary: String = DEFAULT_EVENING,
    val nightSummary: String = DEFAULT_NIGHT,
)

data class TimeShortcutsCallbacks(
    val onMorningClick: () -> Unit = {},
    val onAfternoonClick: () -> Unit = {},
    val onEveningClick: () -> Unit = {},
    val onNightClick: () -> Unit = {},
)

data class AutoDismissState(
    val listEnabled: Boolean = false,
    val editEnabled: Boolean = false,
    val widgetEnabled: Boolean = false,
)

data class AutoDismissCallbacks(
    val onInfo: () -> Unit = {},
    val onList: (Boolean) -> Unit = {},
    val onEdit: (Boolean) -> Unit = {},
    val onWidget: (Boolean) -> Unit = {},
)

data class TimePickerDialogsState(
    val showMorningPicker: Boolean = false,
    val showAfternoonPicker: Boolean = false,
    val showEveningPicker: Boolean = false,
    val showNightPicker: Boolean = false,
    val morningSummary: String = DEFAULT_MORNING,
    val afternoonSummary: String = DEFAULT_AFTERNOON,
    val eveningSummary: String = DEFAULT_EVENING,
    val nightSummary: String = DEFAULT_NIGHT,
)

data class TimePickerDialogsCallbacks(
    val onMorning: (Int) -> Unit = {},
    val onAfternoon: (Int) -> Unit = {},
    val onEvening: (Int) -> Unit = {},
    val onNight: (Int) -> Unit = {},
    val onDismissMorning: () -> Unit = {},
    val onDismissAfternoon: () -> Unit = {},
    val onDismissEvening: () -> Unit = {},
    val onDismissNight: () -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateAndTimeScreen(
    state: DateAndTimeScreenState,
    callbacks: DateAndTimeScreenCallbacks,
) {
    var pickerState by remember { mutableStateOf(TimePickerDialogsState()) }

    Scaffold(
        topBar = { DateAndTimeTopBar(onNavigateBack = callbacks.onNavigateBack) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            FullDateSection(fullDateEnabled = state.fullDateEnabled, onFullDate = callbacks.onFullDate)
            Spacer(modifier = Modifier.height(16.dp))
            TimeShortcutsSection(
                TimeShortcutsState(
                    morningSummary = state.morningSummary,
                    afternoonSummary = state.afternoonSummary,
                    eveningSummary = state.eveningSummary,
                    nightSummary = state.nightSummary,
                ),
                { pickerState = pickerState.copy(showMorningPicker = true) },
                { pickerState = pickerState.copy(showAfternoonPicker = true) },
                { pickerState = pickerState.copy(showEveningPicker = true) },
                { pickerState = pickerState.copy(showNightPicker = true) },
            )
            AutoDismissSection(
                AutoDismissState(
                    listEnabled = state.autoDismissListEnabled,
                    editEnabled = state.autoDismissEditEnabled,
                    widgetEnabled = state.autoDismissWidgetEnabled,
                ),
                callbacks,
            )
            Spacer(modifier = Modifier.height(16.dp))
            if (state.showAutoDismissInfo) {
                AutoDismissInfoDialog(onDismiss = callbacks.onDismissAutoDismissInfo)
            }
            val pickerDialogState = TimePickerDialogsState(
                showMorningPicker = pickerState.showMorningPicker,
                showAfternoonPicker = pickerState.showAfternoonPicker,
                showEveningPicker = pickerState.showEveningPicker,
                showNightPicker = pickerState.showNightPicker,
                morningSummary = state.morningSummary,
                afternoonSummary = state.afternoonSummary,
                eveningSummary = state.eveningSummary,
                nightSummary = state.nightSummary,
            )
            TimePickerDialogs(
                pickerDialogState,
                TimePickerDialogsCallbacks(
                    onMorning = callbacks.onMorning,
                    onAfternoon = callbacks.onAfternoon,
                    onEvening = callbacks.onEvening,
                    onNight = callbacks.onNight,
                    onDismissMorning = {},
                    onDismissAfternoon = {},
                    onDismissEvening = {},
                    onDismissNight = {},
                ),
                {
                    pickerState = pickerState.copy(
                        showMorningPicker = false,
                        showAfternoonPicker = false,
                        showEveningPicker = false,
                        showNightPicker = false,
                        morningSummary = state.morningSummary,
                        afternoonSummary = state.afternoonSummary,
                        eveningSummary = state.eveningSummary,
                        nightSummary = state.nightSummary,
                    )
                }
            )
        }
    }
}

private fun toAutoDismissState(state: DateAndTimeScreenState): AutoDismissState {
    return AutoDismissState(
        listEnabled = state.autoDismissListEnabled,
        editEnabled = state.autoDismissEditEnabled,
        widgetEnabled = state.autoDismissWidgetEnabled,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateAndTimeTopBar(onNavigateBack: () -> Unit) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                SymbolIcon(name = TasksIcons.ARROW_BACK, contentDescription = null)
            }
        },
        title = { Text("Date & Time") },
    )
}

@Composable
private fun FullDateSection(fullDateEnabled: Boolean, onFullDate: (Boolean) -> Unit) {
    SettingsItemCard(modifier = Modifier.padding(horizontal = 16.dp)) {
        SwitchPreferenceRow(title = "Always display full date", checked = fullDateEnabled, onCheckedChange = onFullDate)
    }
}

@Composable
private fun TimeShortcutsSection(
    state: TimeShortcutsState,
    onMorningClick: () -> Unit,
    onAfternoonClick: () -> Unit,
    onEveningClick: () -> Unit,
    onNightClick: () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingsItemCard(position = CardPosition.First) {
            PreferenceRow(title = "Morning", summary = state.morningSummary, onClick = onMorningClick)
        }
        SettingsItemCard(position = CardPosition.Middle) {
            PreferenceRow(title = "Afternoon", summary = state.afternoonSummary, onClick = onAfternoonClick)
        }
        SettingsItemCard(position = CardPosition.Middle) {
            PreferenceRow(title = "Evening", summary = state.eveningSummary, onClick = onEveningClick)
        }
        SettingsItemCard(position = CardPosition.Last) {
            PreferenceRow(title = "Night", summary = state.nightSummary, onClick = onNightClick)
        }
    }
}

@Composable
private fun AutoDismissSection(
    state: AutoDismissState,
    callbacks: DateAndTimeScreenCallbacks,
) {
    SectionHeader("Auto-dismiss date time picker", modifier = Modifier.padding(horizontal = 16.dp),
        onClick = callbacks.onAutoDismissInfo)
    Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingsItemCard(position = CardPosition.First) {
            SwitchPreferenceRow(title = "Task list",
                summary = "Close date time picker after choosing a time on task list",
                checked = state.listEnabled,
                onCheckedChange = callbacks.onAutoDismissList)
        }
        SettingsItemCard(position = CardPosition.Middle) {
            SwitchPreferenceRow(title = "Task edit",
                summary = "Close date time picker after choosing a time on task edit",
                checked = state.editEnabled,
                onCheckedChange = callbacks.onAutoDismissEdit)
        }
        SettingsItemCard(position = CardPosition.Last) {
            SwitchPreferenceRow(title = "Widget",
                summary = "Close date time picker after choosing a time on widget",
                checked = state.widgetEnabled,
                onCheckedChange = callbacks.onAutoDismissWidget)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoDismissInfoDialog(onDismiss: () -> Unit) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(text = "Auto-dismiss date time picker", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 16.dp))
                Text(text = "When enabled, the date time picker will automatically close after you select a time.",
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 24.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("OK") }
                }
            }
        }
    }
}

@Composable
private fun TimePickerDialogs(
    state: TimePickerDialogsState,
    callbacks: TimePickerDialogsCallbacks,
    onDismiss: () -> Unit,
) {
    if (state.showMorningPicker) {
        TimePickerDialog(
            initialTimeMillis = parseTimeString(state.morningSummary),
            onTimeSelected = { callbacks.onMorning(it); onDismiss() },
            onDismiss = callbacks.onDismissMorning,
        )
    }
    if (state.showAfternoonPicker) {
        TimePickerDialog(
            initialTimeMillis = parseTimeString(state.afternoonSummary),
            onTimeSelected = { callbacks.onAfternoon(it); onDismiss() },
            onDismiss = callbacks.onDismissAfternoon,
        )
    }
    if (state.showEveningPicker) {
        TimePickerDialog(
            initialTimeMillis = parseTimeString(state.eveningSummary),
            onTimeSelected = { callbacks.onEvening(it); onDismiss() },
            onDismiss = callbacks.onDismissEvening,
        )
    }
    if (state.showNightPicker) {
        TimePickerDialog(
            initialTimeMillis = parseTimeString(state.nightSummary),
            onTimeSelected = { callbacks.onNight(it); onDismiss() },
            onDismiss = callbacks.onDismissNight,
        )
    }
}

fun parseTimeString(timeString: String): Int =
    try {
        val parts = timeString.split(":")
        val hour = parts[0].toInt()
        val minute = parts[1].toInt()
        (hour * 3600 + minute * 60) * 1000
    } catch (e: NumberFormatException) {
        9 * 3600 * 1000
    }