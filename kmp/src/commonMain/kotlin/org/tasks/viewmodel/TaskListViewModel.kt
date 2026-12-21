package org.tasks.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import com.todoroo.astrid.core.SortHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tasks.compose.throttleLatest
import org.tasks.data.TaskContainer
import org.tasks.data.TaskListQuery.getQuery
import org.tasks.data.TaskSaver
import org.tasks.data.dao.DeletionDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.db.SuspendDbUtils.chunkedMap
import org.tasks.data.entity.Task
import org.tasks.data.fetchTasks
import org.tasks.db.QueryUtils
import org.tasks.filters.EmptyFilter
import org.tasks.filters.Filter
import org.tasks.filters.MyTasksFilter
import org.tasks.filters.SearchFilter
import org.tasks.filters.FilterImpl
import org.tasks.filters.showsSortGroups
import org.tasks.filters.key
import org.tasks.kmp.org.tasks.time.DateFormatter
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.preferences.FilterPreferences
import org.tasks.preferences.QueryPreferences
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.sync.SyncSource
import org.tasks.tasklist.HeaderFormatter
import org.tasks.tasklist.SectionedDataSource
import org.tasks.tasklist.TasksResults
import org.tasks.time.DateTimeUtils2.currentTimeMillis

internal fun QueryPreferences.showingEveryCompletedTask(): QueryPreferences =
    object : QueryPreferences by this {
        override var showCompleted: Boolean
            get() = true
            set(_) {}

        override var showCompletedSubtasks: Boolean
            get() = true
            set(_) {}
    }

internal fun QueryPreferences.withoutGroups(): QueryPreferences =
    object : QueryPreferences by this {
        override var groupMode: Int
            get() = SortHelper.GROUP_NONE
            set(_) {}
    }

internal suspend fun TaskDao.completedTasksToClear(
    preferences: QueryPreferences,
    filter: Filter,
): List<Task> {
    val deleteFilter = FilterImpl(
        sql = QueryUtils.removeOrder(QueryUtils.showHiddenAndCompleted(filter.sql!!)),
    )
    val visible = fetchTasks(preferences.showingEveryCompletedTask(), deleteFilter)
    val folded = visible.filter(TaskContainer::isCollapsed).map(TaskContainer::id)
    return (visible.map(TaskContainer::task) + fetch(folded.chunkedMap { getChildren(it) }))
        .distinctBy(Task::id)
        .filter(Task::isCompleted)
        .filterNot(Task::readOnly)
}

open class TaskListViewModel(
    private val taskDao: TaskDao,
    private val taskDeleter: TaskDeleter,
    private val deletionDao: DeletionDao,
    private val taskSaver: TaskSaver,
    private val taskCompleter: TaskCompleter,
    private val tasksPreferences: TasksPreferences,
    private val headerFormatter: HeaderFormatter,
    private val queryPreferences: QueryPreferences = DefaultQueryPreferences(),
    private val isPerListSortEnabled: Boolean = false,
    refreshFlow: Flow<Unit> = emptyFlow(),
) : ViewModel() {

    data class State(
        val filter: Filter = EmptyFilter(),
        val searchQuery: String? = null,
        val now: Long = currentTimeMillis(),
        val tasks: TasksResults = TasksResults.Loading,
        val tasksFilter: Filter? = null,
        val syncOngoing: Boolean = false,
        val collapsed: Set<Long> = setOf(SectionedDataSource.HEADER_COMPLETED),
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    fun setFilter(filter: Filter) {
        _state.update { it.copy(filter = filter) }
    }

    fun setSearchQuery(query: String?) {
        _state.update { it.copy(searchQuery = query?.trim()) }
    }

    /**
     * The filter the list query actually uses. An active search (non-blank
     * [State.searchQuery]) replaces the selected filter with a search over all
     * tasks; a blank *non-null* query deliberately means "My Tasks".
     *
     * Callers that don't want search semantics must pass `null`. The drawer's
     * raw query string is `""`-initialised, so the UI wiring has to normalise
     * it with `ifBlank { null }` before it reaches [setSearchQuery] - passing
     * the raw blank string through permanently masks the selected filter with
     * My Tasks and makes every list/tag/filter selection a no-op (regression
     * introduced by the drawer search wiring, upstream PR #4803).
     */
    internal fun queryFilterFor(queriedState: State): Filter = when {
        queriedState.searchQuery == null -> queriedState.filter
        queriedState.searchQuery.isBlank() -> MyTasksFilter(title = "My Tasks")
        else -> SearchFilter(title = queriedState.searchQuery!!, query = queriedState.searchQuery!!)
    }

    fun invalidate() {
        _state.update { it.copy(now = currentTimeMillis()) }
    }

    suspend fun getTasksToClear(): List<Long> {
        val filter = _state.value.filter
        val completed = taskDao
            .completedTasksToClear(queryPreferences(filter), filter)
            .map(Task::id)
            .toMutableList()
        completed.removeAll(deletionDao.hasRecurringAncestors(completed))
        return completed
    }

    open fun queryPreferences(filter: Filter): QueryPreferences =
        if (isPerListSortEnabled) {
            FilterPreferences(queryPreferences, tasksPreferences, filter.key())
        } else {
            queryPreferences
        }

    fun onCompleteTask(taskContainer: TaskContainer, newState: Boolean) {
        if (taskContainer.isReadOnly) {
            return
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                taskCompleter.setComplete(taskContainer.task, newState)
            }
        }
    }

    fun toggleSubtasks(taskId: Long, collapsed: Boolean) {
        viewModelScope.launch {
            taskSaver.setCollapsed(taskId, collapsed)
        }
    }

    suspend fun markDeleted(tasks: List<Long>): List<Task> =
        taskDeleter.markDeleted(tasks)

    fun clearCollapsed() {
        _state.update {
            it.copy(collapsed = setOf(SectionedDataSource.HEADER_COMPLETED))
        }
    }

    fun toggleCollapsed(group: Long) {
        _state.update {
            it.copy(
                collapsed = if (it.collapsed.contains(group)) {
                    it.collapsed.minus(group)
                } else {
                    it.collapsed.plus(group)
                }
            )
        }
    }

    init {
        refreshFlow
            .onEach { invalidate() }
            .launchIn(viewModelScope)

        tasksPreferences
            .flow(TasksPreferences.syncSource, SyncSource.NONE.name)
            .map { SyncSource.fromString(it).showIndicator }
            .distinctUntilChanged()
            .onEach { syncOngoing -> _state.update { it.copy(syncOngoing = syncOngoing) } }
            .launchIn(viewModelScope)

        _state
            .map { it.copy(tasks = TasksResults.Loading, tasksFilter = null) }
            .distinctUntilChanged()
            .throttleLatest(333)
            .map { queriedState ->
                val filter = queryFilterFor(queriedState)
                val prefs = queryPreferences(filter)
                Triple(taskDao.fetchTasks(getQuery(prefs, filter)), prefs, queriedState)
            }
            .onEach { (tasks, prefs, queriedState) ->
                val dataSource = SectionedDataSource(
                    tasks = tasks,
                    disableHeaders = !queriedState.filter.showsSortGroups(prefs),
                    groupMode = prefs.groupMode,
                    subtaskMode = prefs.subtaskMode,
                    collapsed = queriedState.collapsed,
                    completedAtBottom = prefs.completedTasksAtBottom,
                )
                if (queriedState.filter.supportsSorting()) {
                    val dateFormatter = DateFormatter.create(is24HourFormat = false)
                    dataSource.formatHeaders { value ->
                        try {
                            headerFormatter.headerString(value, prefs.groupMode, dateFormatter)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            log.e(e) {
                                "Failed to format header $value (groupMode=${prefs.groupMode})"
                            }
                            null
                        }
                    }
                }
                _state.update {
                    if (it.filter == queriedState.filter &&
                        it.collapsed == queriedState.collapsed
                    ) {
                        it.copy(
                            tasks = TasksResults.Results(dataSource),
                            tasksFilter = queriedState.filter,
                        )
                    } else {
                        it
                    }
                }
            }
            .flowOn(Dispatchers.Default)
            .launchIn(viewModelScope)
    }

    companion object {
        private val log = Logger.withTag("TaskListViewModel")
    }
}
