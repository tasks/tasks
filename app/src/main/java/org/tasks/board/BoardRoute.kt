package org.tasks.board

import org.tasks.filters.key
import org.tasks.dialogs.SortSettingsActivity.Companion.EXTRA_FILTER_KEY
import org.tasks.dialogs.SortSettingsActivity.Companion.EXTRA_SOURCE
import org.tasks.analytics.AnalyticsEvents
import org.tasks.dialogs.SortSettingsViewModel
import org.tasks.compose.sort.SortSheetHost
import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.os.bundleOf
import androidx.hilt.lifecycle.viewmodel.compose.rememberHiltViewModelFactory
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.window.core.layout.WindowSizeClass
import androidx.window.layout.WindowMetricsCalculator
import androidx.window.layout.adapter.computeWindowSizeClass
import com.todoroo.astrid.activity.MainActivity
import kotlinx.coroutines.launch
import org.tasks.TaskEditPane
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_ACCOUNT
import org.tasks.compose.FilterSelectionActivity.Companion.EXTRA_LISTS_ONLY
import org.tasks.compose.SaveFailureSnackbar
import org.tasks.compose.drawer.DrawerItem
import org.tasks.compose.edit.LocalTaskEditDependencies
import org.tasks.compose.edit.TaskEditDependencies
import org.tasks.data.NewListAccounts
import org.tasks.compose.home.rememberNewListHandler
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskAttachment
import org.tasks.data.listSettingsClass
import org.tasks.dialogs.FilterPickerHiltViewModel
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.preferences.TasksPreferences
import org.tasks.viewmodel.DrawerViewModel
import org.tasks.viewmodel.PendingTaskSaves
import org.tasks.xr.isXrSupported

fun isBoardSupported(context: Context): Boolean =
    isXrSupported(context) ||
        WindowSizeClass.BREAKPOINTS_V1
            .computeWindowSizeClass(WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(context))
            .isAtLeastBreakpoint(
                WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
                WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND,
            )

@Composable
fun BoardRoute(
    filter: Filter,
    drawerViewModel: DrawerViewModel,
    openTask: Task?,
    onFilterChange: (Filter) -> Unit,
    onTaskOpened: () -> Unit,
    onBack: () -> Unit,
    onAddClick: (DrawerItem.Header) -> Unit,
    onSignIn: () -> Unit,
    onErrorClick: () -> Unit,
    onNewTask: () -> Unit,
    accountForNewList: suspend () -> CaldavAccount,
    boardViewModelFactory: BoardViewModelFactory,
    editViewModelFactory: BoardEditViewModelFactory,
    editDependencies: TaskEditDependencies,
    tasksPreferences: TasksPreferences,
    pendingSaves: PendingTaskSaves,
    treeRegistry: SubtaskTreeRegistry,
    caldavDao: CaldavDao,
    newListAccounts: NewListAccounts,
) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        pendingSaves.flushPending()
    }
    val owner = checkNotNull(LocalViewModelStoreOwner.current as? HasDefaultViewModelProviderFactory)
    val listPicker: FilterPickerHiltViewModel = viewModel(
        key = "board_list_picker",
        factory = rememberHiltViewModelFactory(owner.defaultViewModelProviderFactory),
        extras = MutableCreationExtras(owner.defaultViewModelCreationExtras)
            .apply { set(DEFAULT_ARGS_KEY, bundleOf(EXTRA_LISTS_ONLY to true)) },
    )
    val editors = rememberBoardEditorState(treeRegistry)
    val drafts = rememberSaveable(saver = DraftsSaver) { mutableStateMapOf<String, Task>() }
    LaunchedEffect(editors, drafts) {
        snapshotFlow { editors.openRemoteIds }
            .collect { open -> drafts.keys.retainAll(open) }
    }
    val currentOnTaskOpened by rememberUpdatedState(onTaskOpened)
    val currentOnBack by rememberUpdatedState(onBack)
    val context = LocalContext.current
    val boardSupported = remember(LocalConfiguration.current) { isBoardSupported(context) }
    LaunchedEffect(boardSupported) {
        if (!boardSupported) {
            pendingSaves.flushPending()
            currentOnBack()
        }
    }
    val scope = rememberCoroutineScope()
    val hasWritableList by remember(caldavDao) { caldavDao.watchHasWritableList() }
        .collectAsStateWithLifecycle(initialValue = true)
    val createListForTask = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        result.data
            ?.takeIf { result.resultCode == Activity.RESULT_OK }
            ?.let { IntentCompat.getParcelableExtra(it, MainActivity.OPEN_FILTER, Filter::class.java) }
            ?.let(onFilterChange)
    }
    LaunchedEffect(openTask) {
        val task = openTask ?: return@LaunchedEffect
        if (task.isNew) {
            if (task.isBlank) {
                drafts[task.uuid] = task
                editors.openDraft(task.uuid)
                currentOnTaskOpened()
            } else {
                currentOnBack()
            }
        } else {
            editors.openFromBoard(task.id, task.uuid)
            currentOnTaskOpened()
        }
    }
    var showSortSheet by rememberSaveable { mutableStateOf(false) }
    val sortViewModel: SortSettingsViewModel = viewModel(
        key = "board_sort_${filter.key()}",
        factory = rememberHiltViewModelFactory(owner.defaultViewModelProviderFactory),
        extras = MutableCreationExtras(owner.defaultViewModelCreationExtras)
            .apply { set(DEFAULT_ARGS_KEY, bundleOf(EXTRA_FILTER_KEY to filter.key(), EXTRA_SOURCE to AnalyticsEvents.SOURCE_BOARD)) },
    )
    SortSheetHost(
        showSortSheet = showSortSheet,
        onDismiss = { showSortSheet = false },
        sortState = sortViewModel.state.collectAsStateWithLifecycle().value,
        sortViewModel = sortViewModel,
        completedAndHiddenEnabled = filter.supportsHiddenTasks(),
        manualSortEnabled = filter.supportsManualSort(),
    )
    Box(modifier = Modifier.fillMaxSize()) {
        BoardPane(
            filter = filter,
            createViewModel = boardViewModelFactory::create,
            editors = editors,
            tasksPreferences = tasksPreferences,
            drawerState = drawerViewModel.state.collectAsStateWithLifecycle().value,
            onQueryChange = drawerViewModel::setMenuQuery,
            onToggleCollapsed = drawerViewModel::toggleCollapsed,
            onToggleGroup = drawerViewModel::toggleGroup,
            onRenameGroup = drawerViewModel::renameGroup,
            onDeleteGroup = drawerViewModel::deleteGroup,
            onMoveGroup = drawerViewModel::moveGroup,
            onMoveLists = drawerViewModel::moveInDrawer,
            onFilterChange = onFilterChange,
            onBack = onBack,
            onAddClick = onAddClick,
            onSignIn = onSignIn,
            onErrorClick = onErrorClick,
            onSort = { showSortSheet = true },
            onNewTask = {
                if (hasWritableList) {
                    onNewTask()
                    editors.openNew(filter)
                } else {
                    scope.launch {
                        val account = accountForNewList()
                        createListForTask.launch(
                            Intent(context, account.listSettingsClass())
                                .putExtra(EXTRA_CALDAV_ACCOUNT, account)
                        )
                    }
                }
            },
            editor = { destination ->
                val editViewModel = viewModel {
                    editViewModelFactory.create(destination, filter, drafts[destination.remoteId])
                }
                CompositionLocalProvider(
                    LocalTaskEditDependencies provides editDependencies,
                ) {
                    TaskEditPane(
                        viewModel = editViewModel,
                        filterPickerViewModel = listPicker,
                        filterTint = filter.tint,
                        onOpenSubtask = editors::openSubtask,
                        onClose = { editors.close(destination) },
                        onListsChanged = drawerViewModel::updateFilters,
                        onSignIn = onSignIn,
                        newListDialog = { accountId, onDismiss ->
                            NewListLauncher(newListAccounts, accountId, onDismiss)
                        },
                    )
                }
            },
        )
        SaveFailureSnackbar(
            pendingSaves = pendingSaves,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(16.dp),
        )
    }
}

@Composable
private fun NewListLauncher(
    accounts: NewListAccounts,
    accountId: Long,
    onDismiss: (CaldavFilter?) -> Unit,
) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val createList = rememberNewListHandler(accounts) { currentOnDismiss(it as? CaldavFilter) }
    var launched by rememberSaveable(accountId) { mutableStateOf(false) }
    LaunchedEffect(accountId) {
        if (launched) return@LaunchedEffect
        val account = accounts.getAccount(accountId)
        if (account == null) {
            currentOnDismiss(null)
            return@LaunchedEffect
        }
        launched = true
        createList(account)
    }
}

private val DraftsSaver = listSaver<SnapshotStateMap<String, Task>, Task>(
    save = { it.values.toList() },
    restore = { drafts -> mutableStateMapOf(*drafts.map { it.uuid to it }.toTypedArray()) },
)

private val Task.isBlank: Boolean
    get() = title.isNullOrBlank() && notes.isNullOrBlank() && !hasTransitory(TaskAttachment.KEY)
