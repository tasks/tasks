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

data class DateAndTimeScreenState(
    val fullDateEnabled: Boolean = false,
    val morningSummary: String = "09:00",
    val afternoonSummary: String = "14:00",
    val eveningSummary: String = "18:00",
    val nightSummary: String = "21:00",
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateAndTimeScreen(
    state: DateAndTimeScreenState,
    callbacks: DateAndTimeScreenCallbacks,
) {
    var showMorningPicker by remember { mutableStateOf(false) }
    var showAfternoonPicker by remember { mutableStateOf(false) }
    var showEveningPicker by remember { mutableStateOf(false) }
    var showNightPicker by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            DateAndTimeTopBar(onNavigateBack = callbacks.onNavigateBack)
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(MaterialTheme.colorScheme.surface)
                    .verticalScroll(rememberScrollState()),
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            FullDateSection(
                fullDateEnabled = state.fullDateEnabled,
                onFullDate = callbacks.onFullDate,
            )

            Spacer(modifier = Modifier.height(16.dp))

            TimeShortcutsSection(
                morningSummary = state.morningSummary,
                afternoonSummary = state.afternoonSummary,
                eveningSummary = state.eveningSummary,
                nightSummary = state.nightSummary,
                onMorningClick = { showMorningPicker = true },
                onAfternoonClick = { showAfternoonPicker = true },
                onEveningClick = { showEveningPicker = true },
                onNightClick = { showNightPicker = true },
            )

            AutoDismissSection(
                autoDismissListEnabled = state.autoDismissListEnabled,
                autoDismissEditEnabled = state.autoDismissEditEnabled,
                autoDismissWidgetEnabled = state.autoDismissWidgetEnabled,
                onAutoDismissInfo = callbacks.onAutoDismissInfo,
                onAutoDismissList = callbacks.onAutoDismissList,
                onAutoDismissEdit = callbacks.onAutoDismissEdit,
                onAutoDismissWidget = callbacks.onAutoDismissWidget,
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (state.showAutoDismissInfo) {
                AutoDismissInfoDialog(onDismiss = callbacks.onDismissAutoDismissInfo)
            }

            TimePickerDialogs(
                showMorningPicker = showMorningPicker,
                showAfternoonPicker = showAfternoonPicker,
                showEveningPicker = showEveningPicker,
                showNightPicker = showNightPicker,
                morningSummary = state.morningSummary,
                afternoonSummary = state.afternoonSummary,
                eveningSummary = state.eveningSummary,
                nightSummary = state.nightSummary,
                onMorning = callbacks.onMorning,
                onAfternoon = callbacks.onAfternoon,
                onEvening = callbacks.onEvening,
                onNight = callbacks.onNight,
                onDismissMorning = { showMorningPicker = false },
                onDismissAfternoon = { showAfternoonPicker = false },
                onDismissEvening = { showEveningPicker = false },
                onDismissNight = { showNightPicker = false },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateAndTimeTopBar(onNavigateBack: () -> Unit) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                SymbolIcon(
                    name = TasksIcons.ARROW_BACK,
                    contentDescription = null,
                )
            }
        },
        title = { Text("Date & Time") },
    )
}

@Composable
private fun FullDateSection(
    fullDateEnabled: Boolean,
    onFullDate: (Boolean) -> Unit,
) {
    SettingsItemCard(modifier = Modifier.padding(horizontal = 16.dp)) {
        SwitchPreferenceRow(
            title = "Always display full date",
            checked = fullDateEnabled,
            onCheckedChange = onFullDate,
        )
    }
}

@Composable
private fun TimeShortcutsSection(
    morningSummary: String,
    afternoonSummary: String,
    eveningSummary: String,
    nightSummary: String,
    onMorningClick: () -> Unit,
    onAfternoonClick: () -> Unit,
    onEveningClick: () -> Unit,
    onNightClick: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SettingsItemCard(position = CardPosition.First) {
            PreferenceRow(title = "Morning", summary = morningSummary, onClick = onMorningClick)
        }
        SettingsItemCard(position = CardPosition.Middle) {
            PreferenceRow(title = "Afternoon", summary = afternoonSummary, onClick = onAfternoonClick)
        }
        SettingsItemCard(position = CardPosition.Middle) {
            PreferenceRow(title = "Evening", summary = eveningSummary, onClick = onEveningClick)
        }
        SettingsItemCard(position = CardPosition.Last) {
            PreferenceRow(title = "Night", summary = nightSummary, onClick = onNightClick)
        }
    }
}

@Composable
private fun AutoDismissSection(
    autoDismissListEnabled: Boolean,
    autoDismissEditEnabled: Boolean,
    autoDismissWidgetEnabled: Boolean,
    onAutoDismissInfo: () -> Unit,
    onAutoDismissList: (Boolean) -> Unit,
    onAutoDismissEdit: (Boolean) -> Unit,
    onAutoDismissWidget: (Boolean) -> Unit,
) {
    SectionHeader(
        "Auto-dismiss date time picker",
        modifier = Modifier.padding(horizontal = 16.dp),
        onClick = onAutoDismissInfo,
    )
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        SettingsItemCard(position = CardPosition.First) {
            SwitchPreferenceRow(
                title = "Task list",
                summary = "Close date time picker after choosing a time on task list",
                checked = autoDismissListEnabled,
                onCheckedChange = onAutoDismissList,
            )
        }
        SettingsItemCard(position = CardPosition.Middle) {
            SwitchPreferenceRow(
                title = "Task edit",
                summary = "Close date time picker after choosing a time on task edit",
                checked = autoDismissEditEnabled,
                onCheckedChange = onAutoDismissEdit,
            )
        }
        SettingsItemCard(position = CardPosition.Last) {
            SwitchPreferenceRow(
                title = "Widget",
                summary = "Close date time picker after choosing a time on widget",
                checked = autoDismissWidgetEnabled,
                onCheckedChange = onAutoDismissWidget,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoDismissInfoDialog(onDismiss: () -> Unit) {
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = "Auto-dismiss date time picker",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                Text(
                    text = "When enabled, the date time picker will automatically close after you select a time. This can be useful for quickly setting times without having to manually close the picker.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 24.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("OK")
                    }
                }
            }
        }
    }
}

@Composable
private fun TimePickerDialogs(
    showMorningPicker: Boolean,
    showAfternoonPicker: Boolean,
    showEveningPicker: Boolean,
    showNightPicker: Boolean,
    morningSummary: String,
    afternoonSummary: String,
    eveningSummary: String,
    nightSummary: String,
    onMorning: (Int) -> Unit,
    onAfternoon: (Int) -> Unit,
    onEvening: (Int) -> Unit,
    onNight: (Int) -> Unit,
    onDismissMorning: () -> Unit,
    onDismissAfternoon: () -> Unit,
    onDismissEvening: () -> Unit,
    onDismissNight: () -> Unit,
) {
    if (showMorningPicker) {
        TimePickerDialog(
            initialTimeMillis = parseTimeString(morningSummary),
            onTimeSelected = {
                onMorning(it)
                onDismissMorning()
            },
            onDismiss = onDismissMorning,
        )
    }
    if (showAfternoonPicker) {
        TimePickerDialog(
            initialTimeMillis = parseTimeString(afternoonSummary),
            onTimeSelected = {
                onAfternoon(it)
                onDismissAfternoon()
            },
            onDismiss = onDismissAfternoon,
        )
    }
    if (showEveningPicker) {
        TimePickerDialog(
            initialTimeMillis = parseTimeString(eveningSummary),
            onTimeSelected = {
                onEvening(it)
                onDismissEvening()
            },
            onDismiss = onDismissEvening,
        )
    }
    if (showNightPicker) {
        TimePickerDialog(
            initialTimeMillis = parseTimeString(nightSummary),
            onTimeSelected = {
                onNight(it)
                onDismissNight()
            },
            onDismiss = onDismissNight,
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
        9 * 3600 * 1000 // Default to 9:00
    } catch (e: IndexOutOfBoundsException) {
        9 * 3600 * 1000 // Default to 9:00
    }
