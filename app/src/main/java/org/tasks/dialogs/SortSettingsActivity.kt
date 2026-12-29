package org.tasks.dialogs

import android.content.Context
import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import org.tasks.compose.sort.BottomSheetContent
import org.tasks.compose.sort.SortPicker
import org.tasks.compose.sort.SortSheetMaxWidth
import org.tasks.compose.sort.SortPickerDialog
import org.tasks.compose.sort.SortSheetContent
import org.tasks.compose.sort.completedOptions
import org.tasks.compose.sort.groupOptions
import org.tasks.compose.sort.subtaskOptions
import org.tasks.themes.TasksTheme
import org.tasks.themes.Theme
import javax.inject.Inject
import tasks.kmp.generated.resources.subtasks
import tasks.kmp.generated.resources.sort_sorting
import tasks.kmp.generated.resources.sort_grouping
import tasks.kmp.generated.resources.completed
import tasks.kmp.generated.resources.Res

@AndroidEntryPoint
class SortSettingsActivity : ComponentActivity() {

    @Inject lateinit var theme: Theme

    private val viewModel: SortSettingsViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TasksTheme(
                theme = theme.themeBase.index,
                primary = theme.themeColor.primaryColor,
            ) {
                val scrimColor = if (isSystemInDarkTheme())
                    Color(0x52454545)
                else
                    MaterialTheme.colorScheme.onSurface.copy(.5f)
                val state = viewModel.state.collectAsStateWithLifecycle().value
                val mainSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                var showGroupPicker by rememberSaveable { mutableStateOf(false) }
                var showSortPicker by rememberSaveable { mutableStateOf(false) }
                var showCompletedPicker by rememberSaveable { mutableStateOf(false) }
                var showSubtaskPicker by rememberSaveable { mutableStateOf(false) }
                ModalBottomSheet(
                    modifier = Modifier.statusBarsPadding(),
                    onDismissRequest = {
                        val forceReload = viewModel.forceReload
                        val changedGroup = viewModel.changedGroup
                        setResult(
                            RESULT_OK,
                            Intent()
                                .putExtra(EXTRA_FORCE_RELOAD, forceReload)
                                .putExtra(EXTRA_CHANGED_GROUP, changedGroup)
                        )
                        finish()
                        overridePendingTransition(0, 0)
                    },
                    sheetState = mainSheetState,
                    sheetMaxWidth = SortSheetMaxWidth,
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrimColor = scrimColor,
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    content = {
                        Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .fillMaxWidth()
                        ) {
                            BottomSheetContent(
                                groupMode = state.groupMode,
                                sortMode = state.sortMode,
                                completedMode = state.completedMode,
                                subtaskMode = state.subtaskMode,
                                sortAscending = state.sortAscending,
                                groupAscending = state.groupAscending,
                                completedAscending = state.completedAscending,
                                subtaskAscending = state.subtaskAscending,
                                manualSort = state.manualSort && manualEnabled,
                                astridSort = state.astridSort && astridEnabled,
                                completedAtBottom = state.completedAtBottom,
                                groupOverdue = state.groupOverdue,
                                showCompleted = state.showCompleted,
                                showCompletedSubtasks = state.showCompletedSubtasks,
                                showHidden = state.showHidden,
                                showCompletedAndHiddenOptions = showCompletedAndHiddenOptions,
                                completedAndHiddenEnabled = completedAndHiddenEnabled,
                                setSortAscending = { viewModel.setSortAscending(it) },
                                setGroupAscending = { viewModel.setGroupAscending(it) },
                                setCompletedAscending = { viewModel.setCompletedAscending(it) },
                                setSubtaskAscending = { viewModel.setSubtaskAscending(it) },
                                setCompletedAtBottom = { viewModel.setCompletedAtBottom(it) },
                                setGroupOverdue = { viewModel.setGroupOverdue(it) },
                                setShowCompleted = { viewModel.setShowCompleted(it) },
                                setShowCompletedSubtasks = { viewModel.setShowCompletedSubtasks(it) },
                                setShowHidden = { viewModel.setShowHidden(it) },
                                clickGroupMode = { showGroupPicker = true },
                                clickSortMode = { showSortPicker = true },
                                clickCompletedMode = { showCompletedPicker = true },
                                clickSubtaskMode = { showSubtaskPicker = true },
                            )
                        }
                    }
                )
                if (showGroupPicker) {
                    SortPickerDialog(
                        title = Res.string.sort_grouping,
                        onDismiss = { showGroupPicker = false },
                    ) {
                        SortPicker(
                            selected = state.groupMode,
                            options = groupOptions,
                            onClick = {
                                viewModel.setGroupMode(it)
                                showGroupPicker = false
                            }
                        )
                    }
                }
                if (showSortPicker) {
                    SortPickerDialog(
                        title = Res.string.sort_sorting,
                        onDismiss = { showSortPicker = false },
                    ) {
                        SortSheetContent(
                            manualSortEnabled = manualEnabled,
                            astridSortEnabled = astridEnabled,
                            setManualSort = {
                                viewModel.setManual(true)
                                showSortPicker = false
                            },
                            setAstridSort = {
                                viewModel.setAstrid(true)
                                showSortPicker = false
                            },
                            manualSortSelected = (manualEnabled && state.manualSort) || (astridEnabled && state.astridSort),
                            selected = state.sortMode,
                            onSelected = {
                                viewModel.setSortMode(it)
                                showSortPicker = false
                            }
                        )
                    }
                }
                if (showCompletedPicker) {
                    SortPickerDialog(
                        title = Res.string.completed,
                        onDismiss = { showCompletedPicker = false },
                    ) {
                        SortPicker(
                            selected = state.completedMode,
                            options = completedOptions,
                            onClick = {
                                viewModel.setCompletedMode(it)
                                showCompletedPicker = false
                            }
                        )
                    }
                }
                if (showSubtaskPicker) {
                    SortPickerDialog(
                        title = Res.string.subtasks,
                        onDismiss = { showSubtaskPicker = false },
                    ) {
                        SortPicker(
                            selected = state.subtaskMode,
                            options = subtaskOptions,
                            onClick = {
                                viewModel.setSubtaskMode(it)
                                showSubtaskPicker = false
                            }
                        )
                    }
                }
                LaunchedEffect(Unit) {
                    mainSheetState.show()
                }
            }
        }
    }

    private val manualEnabled: Boolean by lazy {
        intent.getBooleanExtra(EXTRA_MANUAL_ORDER, false)
    }

    private val astridEnabled: Boolean by lazy {
        intent.getBooleanExtra(EXTRA_ASTRID_ORDER, false)
    }

    private val showCompletedAndHiddenOptions: Boolean by lazy {
        intent.getBooleanExtra(EXTRA_SHOW_COMPLETED_AND_HIDDEN_OPTIONS, true)
    }

    private val completedAndHiddenEnabled: Boolean by lazy {
        intent.getBooleanExtra(EXTRA_COMPLETED_AND_HIDDEN_ENABLED, true)
    }

    companion object {
        const val EXTRA_MANUAL_ORDER = "extra_manual_order"
        const val EXTRA_ASTRID_ORDER = "extra_astrid_order"
        const val EXTRA_SHOW_COMPLETED_AND_HIDDEN_OPTIONS = "extra_show_completed_and_hidden_options"
        const val EXTRA_COMPLETED_AND_HIDDEN_ENABLED = "extra_completed_and_hidden_enabled"
        const val EXTRA_WIDGET_ID = "extra_widget_id"
        const val EXTRA_FILTER_KEY = "extra_filter_key"
        const val EXTRA_SOURCE = "extra_source"
        const val EXTRA_FORCE_RELOAD = "extra_force_reload"
        const val EXTRA_CHANGED_GROUP = "extra_changed_group"
        const val WIDGET_NONE = -1

        fun getIntent(
            context: Context,
            manualOrderEnabled: Boolean,
            astridOrderEnabled: Boolean,
            widgetId: Int? = null,
            filterKey: String? = null,
            showCompletedAndHiddenOptions: Boolean = true,
            completedAndHiddenEnabled: Boolean = true,
        ) = Intent(context, SortSettingsActivity::class.java)
            .addFlags(FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra(EXTRA_MANUAL_ORDER, manualOrderEnabled)
            .putExtra(EXTRA_ASTRID_ORDER, astridOrderEnabled)
            .putExtra(EXTRA_SHOW_COMPLETED_AND_HIDDEN_OPTIONS, showCompletedAndHiddenOptions)
            .putExtra(EXTRA_COMPLETED_AND_HIDDEN_ENABLED, completedAndHiddenEnabled)
            .putExtra(EXTRA_FILTER_KEY, filterKey)
            .apply {
                widgetId?.let {
                    putExtra(EXTRA_WIDGET_ID, it)
                }
            }
    }
}
