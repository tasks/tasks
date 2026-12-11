package org.tasks.board

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.tasks.OpenTask
import org.tasks.TaskEditDestination
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.UUIDHelper
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.TagFilter
import org.tasks.openSubtask
import org.tasks.openTaskFromList

@Stable
class BoardEditorState internal constructor(
    internal val backStack: NavBackStack<NavKey>,
    internal val stores: ViewModelStoreProvider,
    internal val states: SaveableStateHolder,
    private val subtaskTrees: SubtaskTreeRegistry,
    private val filterKey: MutableState<String?>,
) {
    val isOpen: Boolean
        get() = backStack.isNotEmpty()

    val openRemoteIds: Set<String>
        get() = backStack.mapNotNullTo(HashSet()) { (it as? TaskEditDestination)?.remoteId }

    fun openFromBoard(taskId: Long, remoteId: String) {
        val destination = TaskEditDestination(
            taskId = taskId,
            remoteId = remoteId,
            inheritParentStatus = true,
        )
        open(
            openTaskFromList(
                backStack = backStack,
                destination = destination,
                heldByEditor = subtaskTrees.holds(taskId, remoteId),
                doomedByEditor = subtaskTrees.isDoomed(taskId, remoteId),
            ),
            destination,
        )
    }

    fun openNew(filter: Filter) {
        openNew(
            TaskEditDestination(
                taskId = 0L,
                remoteId = UUIDHelper.newUUID(),
                listId = (filter as? CaldavFilter)?.calendar?.id,
                tagUuid = (filter as? TagFilter)?.uuid,
            )
        )
    }

    fun openDraft(remoteId: String) {
        openNew(TaskEditDestination(taskId = 0L, remoteId = remoteId))
    }

    private fun openNew(destination: TaskEditDestination) {
        open(
            openTaskFromList(
                backStack = backStack,
                destination = destination,
                heldByEditor = false,
                doomedByEditor = false,
            ),
            destination,
        )
    }

    fun openSubtask(taskId: Long, remoteId: String, isDraft: Boolean) {
        val destination = TaskEditDestination(
            taskId = taskId,
            remoteId = remoteId,
            isSubtaskDraft = isDraft,
            inheritParentStatus = true,
        )
        open(openSubtask(backStack, destination), destination)
    }

    fun close(destination: TaskEditDestination) {
        if (backStack.lastOrNull() == destination) {
            backStack.removeLastOrNull()
        }
    }

    fun clear() {
        backStack.clear()
    }

    fun showingFilter(key: String) {
        val previous = filterKey.value
        filterKey.value = key
        if (previous != null && previous != key) {
            clear()
        }
    }

    private fun open(action: OpenTask, destination: TaskEditDestination) {
        Snapshot.withMutableSnapshot {
            when (action) {
                is OpenTask.Ignore -> Unit
                is OpenTask.Replace -> {
                    backStack.clear()
                    backStack.add(destination)
                }
                is OpenTask.Stack -> backStack.add(destination)
                is OpenTask.Resume -> while (backStack.size > action.index + 1) {
                    backStack.removeLastOrNull()
                }
            }
        }
    }
}

@Composable
fun rememberBoardEditorState(subtaskTrees: SubtaskTreeRegistry): BoardEditorState {
    val backStack = rememberNavBackStack(EditorBackStackConfiguration)
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val stores = remember(owner) {
        ViewModelStoreProvider(owner, parentKey = "board_editors")
    }
    val states = rememberSaveableStateHolder()
    val filterKey = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(backStack, stores, states, subtaskTrees, filterKey) {
        BoardEditorState(backStack, stores, states, subtaskTrees, filterKey)
    }
}

@Composable
fun BoardEditors(
    state: BoardEditorState,
    content: @Composable (TaskEditDestination) -> Unit,
) {
    val openEditors by rememberUpdatedState(state.backStack.toList())
    DisposableEffect(state) {
        onDispose {
            if (state.backStack.isEmpty()) {
                openEditors.asReversed().forEach { key ->
                    state.stores.clearKey(key.toString())
                    state.states.removeState(key.toString())
                }
            }
        }
    }
    NavDisplay(
        backStack = state.backStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator<NavKey>(state.states),
            rememberViewModelStoreNavEntryDecorator<NavKey>(state.stores),
        ),
        entryProvider = entryProvider {
            entry<TaskEditDestination>(
                clazzContentKey = { it.toString() },
            ) { destination ->
                content(destination)
            }
        },
    )
}

class BoardViewModelStores : ViewModel() {
    private val stores = mutableMapOf<Filter, ViewModelStore>()

    fun owner(filter: Filter): ViewModelStoreOwner {
        val store = stores.getOrPut(filter) { ViewModelStore() }
        return object : ViewModelStoreOwner {
            override val viewModelStore = store
        }
    }

    fun retain(filter: Filter) {
        (stores.keys - filter).forEach { stores.remove(it)?.clear() }
    }

    override fun onCleared() {
        stores.values.forEach { it.clear() }
        stores.clear()
    }
}

private val EditorBackStackConfiguration = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(TaskEditDestination::class, TaskEditDestination.serializer())
        }
    }
}
