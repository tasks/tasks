package com.todoroo.astrid.activity

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.todoroo.astrid.activity.MainActivity.Companion.LOAD_FILTER
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_FILTER
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.tasks.data.entity.Task
import org.tasks.filters.Filter
import org.tasks.preferences.DefaultFilterProvider
import javax.inject.Inject

@HiltViewModel
class MainActivityViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val defaultFilterProvider: DefaultFilterProvider,
) : ViewModel() {

    data class State(
        val filter: Filter,
        val task: Task? = null,
    )

    private val _state = MutableStateFlow(
        State(
            filter = savedStateHandle.get<Filter>(OPEN_FILTER)
                ?: savedStateHandle.get<String>(LOAD_FILTER)?.let {
                    runBlocking { defaultFilterProvider.getFilterFromPreference(it) }
                }
                ?: runBlocking { defaultFilterProvider.getStartupFilter() },
            task = savedStateHandle.get<Task>(EXTRA_TASK),
        )
    )
    val state = _state.asStateFlow()

    val taskListViewModels = TaskListViewModelStore()

    override fun onCleared() {
        taskListViewModels.clear()
    }

    private val _editorBackEnabled = MutableStateFlow(true)
    val editorBackEnabled = _editorBackEnabled.asStateFlow()

    fun setEditorBackEnabled(enabled: Boolean) {
        _editorBackEnabled.value = enabled
    }

    private val _openBoard = Channel<Unit>(Channel.CONFLATED)
    val openBoard = _openBoard.receiveAsFlow()

    fun openBoard() {
        _openBoard.trySend(Unit)
    }

    private val _openSearch = Channel<Unit>(Channel.CONFLATED)
    val openSearch = _openSearch.receiveAsFlow()

    fun openSearch() {
        _openSearch.trySend(Unit)
    }

    companion object {
        private const val EXTRA_TASK = "extra_task"
    }

    fun setFilter(
        filter: Filter,
        task: Task? = null,
    ) {
        if (filter == _state.value.filter && task == null) {
            return
        }
        savedStateHandle[EXTRA_TASK] = task
        _state.update {
            it.copy(
                filter = filter,
                task = task,
            )
        }
    }

    fun setTask(task: Task?) {
        savedStateHandle[EXTRA_TASK] = task
        _state.update { it.copy(task = task) }
    }
}
