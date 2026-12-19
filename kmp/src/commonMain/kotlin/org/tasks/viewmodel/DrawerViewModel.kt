package org.tasks.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.tasks.billing.PurchaseState
import org.tasks.compose.drawer.DrawerItem
import org.tasks.compose.throttleLatest
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.TaskDao
import org.tasks.filters.Filter
import org.tasks.filters.FilterProvider
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.filters.SignInPrompt
import org.tasks.preferences.TasksPreferences

private const val TAG = "DrawerViewModel"

open class DrawerViewModel(
    private val filterProvider: FilterProvider,
    private val taskDao: TaskDao,
    private val caldavDao: CaldavDao,
    private val tasksPreferences: TasksPreferences,
    private val purchaseState: PurchaseState,
    refreshFlow: Flow<Unit> = emptyFlow(),
) : ViewModel() {

    data class State(
        val drawerItems: ImmutableList<DrawerItem> = persistentListOf(),
        val searchItems: ImmutableList<DrawerItem> = persistentListOf(),
        val menuQuery: String = "",
        val selectedFilter: Filter? = null,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    init {
        updateFilters()

        refreshFlow
            .throttleLatest(1000)
            .onEach { updateFilters() }
            .launchIn(viewModelScope)
    }

    fun setSelectedFilter(filter: Filter?) {
        _state.update { it.copy(selectedFilter = filter) }
        updateFilters()
    }

    fun updateFilters() {
        viewModelScope.launch(Dispatchers.IO) {
            // Nothing above catches this: viewModelScope's SupervisorJob routes a child failure to
            // the default handler, which on Android takes the process down - over a drawer that
            // could not be listed.
            try {
                val selectedFilter = _state.value.selectedFilter
                filterProvider
                    .drawerItems()
                    .map { item -> item.toDrawerItem(selectedFilter) }
                    .let { filters ->
                        _state.update { it.copy(drawerItems = filters.toPersistentList()) }
                    }
                val query = _state.value.menuQuery
                if (query.isNotBlank()) {
                    updateSearch(query, selectedFilter)
                }
            } catch (e: CancellationException) {
                // A RuntimeException on the JVM, so the catch below would log a cancelled scope -
                // signing out, or the activity going away - as a failure.
                throw e
            } catch (e: Exception) {
                Logger.e(e, tag = TAG) { "Failed to update filters" }
            }
        }
    }

    fun setMenuQuery(query: String) {
        _state.update { it.copy(menuQuery = query) }
        if (query.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) {
                updateSearch(query, _state.value.selectedFilter)
            }
        }
    }

    private suspend fun updateSearch(query: String, selectedFilter: Filter?) {
        filterProvider
            .allFilters()
            .filter { it.title.contains(query, ignoreCase = true) }
            .map { it.toDrawerItem(purchaseState, taskDao, selectedFilter) }
            .let { filters ->
                _state.update { it.copy(searchItems = filters.toPersistentList()) }
            }
    }

    fun toggleCollapsed(subheader: NavigationDrawerSubheader) {
        viewModelScope.launch(Dispatchers.IO) {
            toggleCollapsed(subheader, caldavDao, tasksPreferences)
            updateFilters()
        }
    }

    private suspend fun org.tasks.filters.FilterListItem.toDrawerItem(
        selectedFilter: Filter?,
    ): DrawerItem = when (this) {
        is Filter -> toDrawerItem(purchaseState, taskDao, selectedFilter)
        is NavigationDrawerSubheader -> DrawerItem.Header(
            title = title ?: "",
            collapsed = isCollapsed,
            hasError = error,
            canAdd = addIntentRc != 0,
            hasChildren = childCount > 0,
            openTaskApp = openTaskApp,
            header = this,
        )
        is SignInPrompt -> DrawerItem.SignIn
        else -> throw IllegalArgumentException()
    }
}
