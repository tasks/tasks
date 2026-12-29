package org.tasks.viewmodel

import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.tasks.compose.drawer.DrawerItem
import org.tasks.compose.throttleLatest
import org.tasks.data.TaskMatch
import org.tasks.data.TaskSaver
import org.tasks.data.dao.DeletionDao
import org.tasks.data.dao.SearchDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.db.SearchTerms
import org.tasks.filters.EmptyFilter
import org.tasks.filters.Filter
import org.tasks.filters.SearchFilter
import org.tasks.filters.canScopeSearch
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.preferences.QueryPreferences
import org.tasks.preferences.SearchPreferences
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.tasklist.HeaderFormatter
import org.tasks.tasklist.TasksResults

fun searchFilter(query: String, scope: Filter? = null): Filter =
    query.trim()
        .takeIf { SearchTerms.parse(it).all.isNotEmpty() }
        ?.let { SearchFilter(title = it, query = it, scope = scope) }
        ?: EmptyFilter()

const val SEARCH_DEBOUNCE_MILLIS = 300L

data class SearchResults(
    val filter: Filter = EmptyFilter(),
    val tasks: TasksResults = TasksResults.Loading,
    val matchingFilters: List<DrawerItem.Filter> = emptyList(),
    val comments: List<TaskMatch> = emptyList(),
    val attachments: List<TaskMatch> = emptyList(),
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
    private val searchDao: SearchDao,
    private val searchFilters: suspend (String) -> List<DrawerItem.Filter> = { emptyList() },
) : TaskListViewModel(
    taskDao = taskDao,
    taskDeleter = taskDeleter,
    deletionDao = deletionDao,
    taskSaver = taskSaver,
    taskCompleter = taskCompleter,
    tasksPreferences = tasksPreferences,
    headerFormatter = headerFormatter,
    queryPreferences = SearchPreferences(queryPreferences, tasksPreferences),
    refreshFlow = refreshFlow,
) {
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _scope = MutableStateFlow<Filter?>(null)
    val scope = _scope.asStateFlow()

    private val _searchEverything = MutableStateFlow(true)
    val searchEverything = _searchEverything.asStateFlow()

    private val matches = MutableStateFlow(Matches(EmptyFilter()))

    val results: StateFlow<SearchResults> = combine(state, matches) { state, matches ->
        val filter = state.filter
        when {
            filter is EmptyFilter -> SearchResults()
            filter == state.tasksFilter && filter == matches.filter ->
                SearchResults(
                    filter = filter,
                    tasks = state.tasks,
                    matchingFilters = matches.filters,
                    comments = matches.comments,
                    attachments = matches.attachments,
                )
            else -> null
        }
    }
        .filterNotNull()
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchResults())

    init {
        @OptIn(FlowPreview::class)
        combine(
            _query
                .map { it.trim() }
                .distinctUntilChanged()
                .debounce { if (it.isEmpty()) 0L else SEARCH_DEBOUNCE_MILLIS },
            _scope,
            _searchEverything,
        ) { query, scope, everything -> searchFilter(query, scope?.takeUnless { everything }) }
            .distinctUntilChanged()
            .onEach { setFilter(it) }
            .launchIn(viewModelScope)

        state
            .map { it.filter to it.now }
            .distinctUntilChanged()
            .throttleLatest(333)
            .map { (filter, _) -> matches(filter) }
            .onEach { matches.value = it }
            .flowOn(Dispatchers.Default)
            .launchIn(viewModelScope)
    }

    private suspend fun matches(filter: Filter): Matches =
        if (filter is SearchFilter) {
            Matches(
                filter = filter,
                filters = matchingFilters(filter),
                comments = searchDao.taskMatches(filter.commentsSql(queryPreferences)),
                attachments = searchDao.taskMatches(filter.attachmentsSql(queryPreferences)),
            )
        } else {
            Matches(filter)
        }

    private suspend fun matchingFilters(filter: Filter): List<DrawerItem.Filter> =
        if (filter !is SearchFilter || filter.scope != null) {
            emptyList()
        } else {
            try {
                searchFilters(filter.query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.e(e) { "Failed to search lists" }
                emptyList()
            }
        }

    override fun queryPreferences(filter: Filter): QueryPreferences = queryPreferences

    fun setQuery(query: String) {
        _query.value = query
    }

    fun setScope(filter: Filter?) {
        _scope.value = filter?.takeIf { it.canScopeSearch() }
    }

    fun setSearchEverything(everything: Boolean) {
        _searchEverything.value = everything
    }

    private data class Matches(
        val filter: Filter,
        val filters: List<DrawerItem.Filter> = emptyList(),
        val comments: List<TaskMatch> = emptyList(),
        val attachments: List<TaskMatch> = emptyList(),
    )

    companion object {
        private val log = Logger.withTag("SearchViewModel")
    }
}
