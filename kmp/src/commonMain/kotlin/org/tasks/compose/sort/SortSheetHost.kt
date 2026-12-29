package org.tasks.compose.sort

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.tasks.compose.TasksModalBottomSheet
import tasks.kmp.generated.resources.back
import org.tasks.themes.TasksIcons
import org.tasks.compose.rememberSpatialDialogHost
import org.tasks.compose.components.SymbolIcon
import org.tasks.compose.PlatformBackHandler
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.StringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import org.tasks.viewmodel.SortSettingsViewModel
import tasks.kmp.generated.resources.subtasks
import tasks.kmp.generated.resources.sort_sorting
import tasks.kmp.generated.resources.sort_grouping
import tasks.kmp.generated.resources.completed
import tasks.kmp.generated.resources.Res

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortSheetHost(
    showSortSheet: Boolean,
    onDismiss: () -> Unit,
    sortState: SortSettingsViewModel.ViewState,
    sortViewModel: SortSettingsViewModel,
    completedAndHiddenEnabled: Boolean,
    manualSortEnabled: Boolean = false,
    searching: Boolean = false,
) {
    if (!showSortSheet) return

    var picker by rememberSaveable { mutableStateOf<SortPickerKind?>(null) }
    val inline = rememberSpatialDialogHost() != null
    val options: @Composable (SortPickerKind) -> Unit = { kind ->
        SortPickerOptions(
            kind = kind,
            sortState = sortState,
            sortViewModel = sortViewModel,
            manualSortEnabled = manualSortEnabled,
            searching = searching,
            onPicked = { picker = null },
        )
    }
    TasksModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        sheetMaxWidth = SortSheetMaxWidth,
    ) {
        val open = picker
        if (inline && open != null) {
            PlatformBackHandler(enabled = true) { picker = null }
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    IconButton(onClick = { picker = null }) {
                        SymbolIcon(TasksIcons.ARROW_BACK, contentDescription = stringResource(Res.string.back))
                    }
                    Text(
                        text = stringResource(open.title),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                options(open)
            }
        } else {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
            ) {
                BottomSheetContent(
                    groupMode = sortState.groupMode,
                    sortMode = sortState.sortMode,
                    completedMode = sortState.completedMode,
                    subtaskMode = sortState.subtaskMode,
                    sortAscending = sortState.sortAscending,
                    groupAscending = sortState.groupAscending,
                    completedAscending = sortState.completedAscending,
                    subtaskAscending = sortState.subtaskAscending,
                    manualSort = sortState.manualSort && manualSortEnabled,
                    astridSort = false,
                    completedAtBottom = sortState.completedAtBottom,
                    showCompleted = sortState.showCompleted,
                    showCompletedSubtasks = sortState.showCompletedSubtasks,
                    showHidden = sortState.showHidden,
                    showCompletedAndHiddenOptions = true,
                    completedAndHiddenEnabled = completedAndHiddenEnabled,
                    setSortAscending = { sortViewModel.setSortAscending(it) },
                    setGroupAscending = { sortViewModel.setGroupAscending(it) },
                    setCompletedAscending = { sortViewModel.setCompletedAscending(it) },
                    setSubtaskAscending = { sortViewModel.setSubtaskAscending(it) },
                    setCompletedAtBottom = { sortViewModel.setCompletedAtBottom(it) },
                    setShowCompleted = { sortViewModel.setShowCompleted(it) },
                    setShowCompletedSubtasks = { sortViewModel.setShowCompletedSubtasks(it) },
                    setShowHidden = { sortViewModel.setShowHidden(it) },
                    clickGroupMode = { picker = SortPickerKind.GROUP },
                    clickSortMode = { picker = SortPickerKind.SORT },
                    clickCompletedMode = { picker = SortPickerKind.COMPLETED },
                    clickSubtaskMode = { picker = SortPickerKind.SUBTASK },
                    searching = searching,
                )
            }
        }
    }
    val open = picker
    if (!inline && open != null) {
        SortPickerDialog(title = open.title, onDismiss = { picker = null }) {
            options(open)
        }
    }
}

enum class SortPickerKind(val title: StringResource) {
    GROUP(Res.string.sort_grouping),
    SORT(Res.string.sort_sorting),
    COMPLETED(Res.string.completed),
    SUBTASK(Res.string.subtasks),
}

@Composable
private fun SortPickerOptions(
    kind: SortPickerKind,
    sortState: SortSettingsViewModel.ViewState,
    sortViewModel: SortSettingsViewModel,
    manualSortEnabled: Boolean,
    searching: Boolean,
    onPicked: () -> Unit,
) {
    when (kind) {
        SortPickerKind.GROUP -> SortPicker(
            selected = sortState.groupMode,
            options = groupOptions,
            onClick = {
                sortViewModel.setGroupMode(it)
                onPicked()
            },
        )
        SortPickerKind.SORT -> SortSheetContent(
            manualSortEnabled = manualSortEnabled,
            astridSortEnabled = false,
            manualSortSelected = manualSortEnabled && sortState.manualSort,
            selected = sortState.sortMode,
            setManualSort = {
                sortViewModel.setManual(true)
                onPicked()
            },
            setAstridSort = {},
            onSelected = {
                sortViewModel.setSortMode(it)
                onPicked()
            },
            searching = searching,
        )
        SortPickerKind.COMPLETED -> SortPicker(
            selected = sortState.completedMode,
            options = completedOptions,
            onClick = {
                sortViewModel.setCompletedMode(it)
                onPicked()
            },
        )
        SortPickerKind.SUBTASK -> SortPicker(
            selected = sortState.subtaskMode,
            options = subtaskOptions,
            onClick = {
                sortViewModel.setSubtaskMode(it)
                onPicked()
            },
        )
    }
}
