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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.tasks.compose.TasksModalBottomSheet
import org.tasks.viewmodel.SortSettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortSheetHost(
    showSortSheet: Boolean,
    onDismiss: () -> Unit,
    sortState: SortSettingsViewModel.ViewState,
    sortViewModel: SortSettingsViewModel,
    completedAndHiddenEnabled: Boolean,
    manualSortEnabled: Boolean = false,
) {
    if (!showSortSheet) return

    var showGroupPicker by remember { mutableStateOf(false) }
    var showSortPicker by remember { mutableStateOf(false) }
    var showCompletedPicker by remember { mutableStateOf(false) }
    var showSubtaskPicker by remember { mutableStateOf(false) }
    TasksModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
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
                clickGroupMode = { showGroupPicker = true },
                clickSortMode = { showSortPicker = true },
                clickCompletedMode = { showCompletedPicker = true },
                clickSubtaskMode = { showSubtaskPicker = true },
            )
        }
    }
    if (showGroupPicker) {
        TasksModalBottomSheet(
            onDismissRequest = { showGroupPicker = false },
            containerColor = MaterialTheme.colorScheme.surface,
            scrimColor = Color.Transparent,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
            ) {
                SortPicker(
                    selected = sortState.groupMode,
                    options = groupOptions,
                    onClick = {
                        sortViewModel.setGroupMode(it)
                        showGroupPicker = false
                    }
                )
            }
        }
    }
    if (showSortPicker) {
        TasksModalBottomSheet(
            onDismissRequest = { showSortPicker = false },
            containerColor = MaterialTheme.colorScheme.surface,
            scrimColor = Color.Transparent,
        ) {
            SortSheetContent(
                manualSortEnabled = manualSortEnabled,
                astridSortEnabled = false,
                manualSortSelected = manualSortEnabled && sortState.manualSort,
                selected = sortState.sortMode,
                setManualSort = {
                    sortViewModel.setManual(true)
                    showSortPicker = false
                },
                setAstridSort = {},
                onSelected = {
                    sortViewModel.setSortMode(it)
                    showSortPicker = false
                }
            )
        }
    }
    if (showCompletedPicker) {
        TasksModalBottomSheet(
            onDismissRequest = { showCompletedPicker = false },
            containerColor = MaterialTheme.colorScheme.surface,
            scrimColor = Color.Transparent,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
            ) {
                SortPicker(
                    selected = sortState.completedMode,
                    options = completedOptions,
                    onClick = {
                        sortViewModel.setCompletedMode(it)
                        showCompletedPicker = false
                    }
                )
            }
        }
    }
    if (showSubtaskPicker) {
        TasksModalBottomSheet(
            onDismissRequest = { showSubtaskPicker = false },
            containerColor = MaterialTheme.colorScheme.surface,
            scrimColor = Color.Transparent,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
            ) {
                SortPicker(
                    selected = sortState.subtaskMode,
                    options = subtaskOptions,
                    onClick = {
                        sortViewModel.setSubtaskMode(it)
                        showSubtaskPicker = false
                    }
                )
            }
        }
    }
}
