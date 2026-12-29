package org.tasks.search

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tasks.R
import org.tasks.analytics.AnalyticsEvents
import org.tasks.compose.home.SystemBarScrim
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.compose.home.TaskDetailPane
import org.tasks.compose.home.rememberTaskPaneNavigator
import org.tasks.compose.search.SearchScreen
import org.tasks.compose.sort.SortSheetHost
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.entity.Task
import org.tasks.filters.Filter
import org.tasks.themes.FilterTheme
import org.tasks.viewmodel.SortSettingsViewModel

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun SearchRoute(
    scope: Filter,
    task: Task?,
    chipDataProvider: ChipDataProvider,
    subtaskTrees: SubtaskTreeRegistry,
    onTaskClick: (Task) -> Unit,
    onCompleteTask: () -> Unit,
    onFilterClick: (Filter) -> Unit,
    onCreateTask: (Filter?, String) -> Unit,
    onBack: () -> Unit,
    viewModel: SearchHiltViewModel = hiltViewModel(),
) {
    val tint = scope.tint
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val searchScope by viewModel.scope.collectAsStateWithLifecycle()
    val searchEverything by viewModel.searchEverything.collectAsStateWithLifecycle()
    val sortViewModel = viewModel(key = "search-sort") {
        SortSettingsViewModel(
            preferences = viewModel.queryPreferences,
            reporting = viewModel.reporting,
            refreshBroadcaster = viewModel.refreshBroadcaster,
            source = AnalyticsEvents.SOURCE_SEARCH,
        )
    }
    val sortState by sortViewModel.state.collectAsStateWithLifecycle()
    var showSortSheet by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(viewModel, scope) {
        viewModel.setScope(scope)
    }
    val deletions by remember(subtaskTrees) { subtaskTrees.deletions }
        .collectAsStateWithLifecycle(initialValue = emptyMap())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val undoLabel = stringResource(R.string.DLG_undo)
    LaunchedEffect(viewModel, context, lifecycle, undoLabel) {
        viewModel.taskCompletions
            .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
            .collectLatest { intent ->
                val message = viewModel.completionMessages.create(context, intent)
                    ?: return@collectLatest
                val result = snackbar.showSnackbar(
                    message = message.text,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    withContext(NonCancellable) { message.undo() }
                }
            }
    }
    val windowInsets = WindowInsets.systemBars.asPaddingValues()
    val navigator = rememberTaskPaneNavigator(task)
    val isListVisible =
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded
    val isDetailVisible =
        navigator.scaffoldValue[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded
    BackHandler(enabled = task == null) {
        if (isDetailVisible && !isListVisible && navigator.canNavigateBack()) {
            scope.launch { navigator.navigateBack() }
        } else {
            onBack()
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        ListDetailPaneScaffold(
            directive = navigator.scaffoldDirective,
            value = navigator.scaffoldValue,
            listPane = {
                FilterTheme(tint = tint) {
                    Box {
                        SearchScreen(
                            query = query,
                            results = results,
                            scope = searchScope,
                            searchEverything = searchEverything,
                            onSearchEverythingChange = viewModel::setSearchEverything,
                            chipDataProvider = chipDataProvider,
                            deletions = deletions,
                            onQueryChange = viewModel::setQuery,
                            onBack = onBack,
                            onTaskClick = { onTaskClick(it.task) },
                            onCompleteTask = { container, completed ->
                                viewModel.onCompleteTask(container, completed)
                                if (completed) {
                                    onCompleteTask()
                                }
                            },
                            onToggleGroup = viewModel::toggleCollapsed,
                            onToggleSubtasks = viewModel::toggleSubtasks,
                            onFilterClick = onFilterClick,
                            onCreateTask = onCreateTask,
                            is24Hour = DateFormat.is24HourFormat(context),
                            containerColor = MaterialTheme.colorScheme.background,
                            onSortClick = { showSortSheet = true },
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.background)
                                .windowInsetsPadding(
                                    WindowInsets.systemBars.only(
                                        if (isDetailVisible) WindowInsetsSides.Start else WindowInsetsSides.Horizontal
                                    )
                                ),
                        )
                        SnackbarHost(
                            hostState = snackbar,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .imePadding()
                                .padding(bottom = 88.dp),
                        )
                        SortSheetHost(
                            showSortSheet = showSortSheet,
                            onDismiss = { showSortSheet = false },
                            sortState = sortState,
                            sortViewModel = sortViewModel,
                            completedAndHiddenEnabled = true,
                            searching = true,
                        )
                    }
                }
            },
            detailPane = {
                TaskDetailPane(
                    task = task,
                    showPlaceholder = isListVisible && isDetailVisible,
                    windowInsets = windowInsets,
                )
            },
        )
        SystemBarScrim(
            modifier = Modifier
                .windowInsetsTopHeight(WindowInsets.systemBars)
                .align(Alignment.TopCenter),
        )
    }
}
