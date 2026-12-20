package org.tasks.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.tasks.data.TaskSaver
import org.tasks.data.dao.DeletionDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.db.SearchTerms
import org.tasks.filters.EmptyFilter
import org.tasks.filters.Filter
import org.tasks.filters.SearchFilter
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.preferences.QueryPreferences
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.tasklist.HeaderFormatter
import org.tasks.tasklist.TasksResults

fun searchFilter(query: String): Filter =
    query.trim()
        .takeIf { SearchTerms.parse(it).all.isNotEmpty() }
        ?.let { SearchFilter(title = it, query = it) }
        ?: EmptyFilter()

const val SEARCH_DEBOUNCE_MILLIS = 300L

data class SearchResults(
    val filter: Filter = EmptyFilter(),
    val tasks: TasksResults = TasksResults.Loading,
)

open class SearchViewModel(
    taskDao: TaskDao,
    taskDeleter: TaskDeleter,
    deletionDao: DeletionDao,
    taskSaver: TaskSaver,
    taskCompleter: TaskCompleter,
    tasksPreferences: TasksPreferences,
    headerFormatter: HeaderFormatter,
    queryPreferences: QueryPreferences = DefaultQueryPreferences(),
    refreshFlow: Flow<Unit> = emptyFlow(),
) : TaskListViewModel(
    taskDao = taskDao,
    taskDeleter = taskDeleter,
    deletionDao = deletionDao,
    taskSaver = taskSaver,
    taskCompleter = taskCompleter,
    tasksPreferences = tasksPreferences,
    headerFormatter = headerFormatter,
    queryPreferences = queryPreferences,
    refreshFlow = refreshFlow,
) {
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    val results: StateFlow<SearchResults> = state
        .mapNotNull {
            when (it.filter) {
                is EmptyFilter -> SearchResults()
                it.tasksFilter -> SearchResults(filter = it.filter, tasks = it.tasks)
                else -> null
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchResults())

    init {
        @OptIn(FlowPreview::class)
        _query
            .map { it.trim() }
            .distinctUntilChanged()
            .debounce { if (it.isEmpty()) 0L else SEARCH_DEBOUNCE_MILLIS }
            .map { searchFilter(it) }
            .distinctUntilChanged()
            .onEach(::setFilter)
            .flowOn(Dispatchers.Default)
            .launchIn(viewModelScope)
    }

    override fun queryPreferences(filter: Filter): QueryPreferences =
        super.queryPreferences(filter).withoutGroups()

    fun setQuery(query: String) {
        _query.value = query
    }
}
