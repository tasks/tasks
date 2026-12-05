package org.tasks.board

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import org.tasks.TaskEditDestination
import org.tasks.compose.board.BoardScreen
import org.tasks.compose.board.rememberBoardSettings
import org.tasks.compose.drawer.DrawerItem
import org.tasks.compose.drawer.TaskListDrawer
import org.tasks.filters.DrawerLayout
import org.tasks.filters.Filter
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.filters.key
import org.tasks.preferences.TasksPreferences
import org.tasks.viewmodel.DrawerViewModel

@Composable
fun BoardPane(
    filter: Filter,
    createViewModel: (Filter) -> BoardViewModel,
    editors: BoardEditorState,
    tasksPreferences: TasksPreferences,
    drawerState: DrawerViewModel.State,
    onQueryChange: (String) -> Unit,
    onToggleCollapsed: (NavigationDrawerSubheader) -> Unit,
    onToggleGroup: (DrawerItem.Group) -> Unit,
    onFilterChange: (Filter) -> Unit,
    onBack: () -> Unit,
    editor: (@Composable (TaskEditDestination) -> Unit)?,
    modifier: Modifier = Modifier,
    onAddClick: (DrawerItem.Header) -> Unit = {},
    onSignIn: () -> Unit = {},
    onErrorClick: () -> Unit = {},
    onNewTask: (() -> Unit)? = null,
    onSort: (() -> Unit)? = null,
    onRenameGroup: (DrawerItem.Group, String) -> Unit = { _, _ -> },
    onDeleteGroup: (DrawerItem.Group) -> Unit = {},
    onMoveGroup: (DrawerItem.Group, Int) -> Unit = { _, _ -> },
    onMoveLists: (String, DrawerLayout) -> Unit = { _, _ -> },
) {
    val boardStores = viewModel { BoardViewModelStores() }
    val boardOwner = remember(filter) { boardStores.owner(filter) }
    val boardViewModel = viewModel(viewModelStoreOwner = boardOwner) { createViewModel(filter) }
    val boardState by boardViewModel.state.collectAsState()
    LaunchedEffect(filter) {
        boardStores.retain(filter)
    }
    val filterKey = filter.key()
    SideEffect {
        editors.showingFilter(filterKey)
    }
    val currentOnQueryChange by rememberUpdatedState(onQueryChange)
    DisposableEffect(Unit) {
        onDispose { currentOnQueryChange("") }
    }
    val drawerListState = rememberLazyListState()
    val boardSettings = rememberBoardSettings(tasksPreferences)
    BoardScreen(
        state = boardState,
        onDrop = boardViewModel::onDrop,
        onBack = onBack,
        modifier = modifier,
        onCardClick = { card -> editors.openFromBoard(card.id, card.task.task.uuid) },
        onToggleSubtasks = boardViewModel::toggleSubtasks,
        onToggleGroup = boardViewModel::toggleGroup,
        settings = boardSettings.settings,
        onSettingsChange = boardSettings.onChange,
        startPanel = { closePanel ->
            TaskListDrawer(
                drawerOpen = true,
                drawerState = drawerState,
                onQueryChange = onQueryChange,
                onClick = { item ->
                    when (item) {
                        is DrawerItem.Filter -> {
                            if (item.filter.key() != filter.key()) {
                                onFilterChange(item.filter)
                            }
                            onQueryChange("")
                            closePanel()
                        }
                        is DrawerItem.Header -> onToggleCollapsed(item.header)
                        is DrawerItem.Group -> onToggleGroup(item)
                        is DrawerItem.SignIn -> {}
                    }
                },
                onAddClick = { header ->
                    onQueryChange("")
                    closePanel()
                    onAddClick(header)
                },
                onErrorClick = onErrorClick,
                onSignIn = onSignIn,
                onRenameGroup = onRenameGroup,
                onDeleteGroup = onDeleteGroup,
                onMoveGroup = onMoveGroup,
                onMoveLists = onMoveLists,
                listState = drawerListState,
            )
        },
        onDismissEditor = { editors.clear() },
        onNewTask = onNewTask?.takeIf { filter.isWritable },
        onSort = onSort,
        onFullSpaceRequested = boardViewModel::onFullSpaceRequested,
        editor = editor?.takeIf { editors.isOpen }?.let { content ->
            { BoardEditors(editors, content) }
        },
    )
}
