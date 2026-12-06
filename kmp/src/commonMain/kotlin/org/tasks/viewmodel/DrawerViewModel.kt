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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.tasks.billing.PurchaseState
import org.tasks.compose.drawer.DrawerItem
import org.tasks.compose.throttleLatest
import org.tasks.data.NO_COUNT
import org.tasks.data.count
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.TaskDao
import org.tasks.filters.CaldavFilter
import org.tasks.filters.DrawerLayout
import org.tasks.filters.Filter
import org.tasks.filters.FilterListItem
import org.tasks.filters.FilterProvider
import org.tasks.filters.ListGroupHeader
import org.tasks.filters.ListGroupStore
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.filters.SignInPrompt
import org.tasks.preferences.TasksPreferences
import org.tasks.kmp.org.tasks.themes.ColorProvider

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

    private val listGroups = ListGroupStore(tasksPreferences)

    init {
        updateFilters()

        refreshFlow
            .throttleLatest(1000)
            .onEach { updateFilters() }
            .launchIn(viewModelScope)

        // Groups live in the preferences, which the refresh flow does not see: folding a group or
        // picking one in the list settings shows up through here.
        listGroups.changes()
            .drop(1)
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
                    .toDrawerItems(selectedFilter)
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
            .map { item ->
                DrawerItem.Filter(
                    title = item.title,
                    icon = item.resolveIcon(purchaseState),
                    color = if (purchaseState.purchasedThemes() || ColorProvider.isFreeColor(item.tint)) item.tint else 0,
                    adjustColor = item.tint != 0,
                    count = item.count.takeIf { it != NO_COUNT } ?: try {
                        taskDao.count(item)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Logger.e(e, tag = TAG) { "Failed to count tasks" }
                        0
                    },
                    selected = selectedFilter?.let { item.areItemsTheSame(it) } ?: false,
                    shareCount = if (item is CaldavFilter) item.principals else 0,
                    filter = item,
                )
            }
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

    fun toggleGroup(group: DrawerItem.Group) {
        viewModelScope.launch(Dispatchers.IO) {
            listGroups.toggleCollapsed(group.accountUuid, group.groupId)
        }
    }

    fun renameGroup(group: DrawerItem.Group, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            listGroups.renameGroup(group.accountUuid, group.groupId, name)
        }
    }

    /** [offset] -1 moves the group up, +1 down. */
    fun moveGroup(group: DrawerItem.Group, offset: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            listGroups.moveGroup(group.accountUuid, group.groupId, offset)
        }
    }

    /**
     * Store a drag and drop in the drawer: the shared order and group membership of [layout], and
     * the usual list order field for the account's lists in the order shown (as Customize drawer).
     */
    fun moveInDrawer(accountUuid: String, layout: DrawerLayout) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                listGroups.setLayout(accountUuid, layout)
                val calendars = caldavDao.getCalendarsByAccount(accountUuid).associateBy { it.uuid }
                layout.lists.forEachIndexed { order, uuid ->
                    calendars[uuid]?.takeIf { it.order != order }?.let { caldavDao.setOrder(it.id, order) }
                }
                updateFilters()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(e, tag = TAG) { "Failed to store drawer move" }
            }
        }
    }

    fun deleteGroup(group: DrawerItem.Group) {
        viewModelScope.launch(Dispatchers.IO) {
            listGroups.deleteGroup(group.accountUuid, group.groupId, group.lists)
        }
    }

    private suspend fun List<FilterListItem>.toDrawerItems(selectedFilter: Filter?): List<DrawerItem> =
        withGroupRows(
            toDrawerItem = { it.toDrawerItem(selectedFilter) },
            count = { it.drawerCount() },
        )

    private suspend fun Filter.drawerCount(): Int =
        count.takeIf { it != NO_COUNT } ?: try {
            taskDao.count(this)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e, tag = TAG) { "Failed to count tasks" }
            0
        }

    private suspend fun org.tasks.filters.FilterListItem.toDrawerItem(
        selectedFilter: Filter?,
    ): DrawerItem = when (this) {
        is Filter -> DrawerItem.Filter(
            title = title,
            icon = resolveIcon(purchaseState),
            color = if (purchaseState.purchasedThemes() || ColorProvider.isFreeColor(tint)) tint else 0,
            adjustColor = tint != 0,
            count = drawerCount(),
            selected = selectedFilter?.let { areItemsTheSame(it) } ?: false,
            shareCount = if (this is CaldavFilter) principals else 0,
            filter = this,
        )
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

/**
 * Drawer rows for [items], with a group row for each [ListGroupHeader]. Lists in that group that
 * follow it are indented; a collapsed group shows the summed count of its lists.
 */
internal suspend fun List<FilterListItem>.withGroupRows(
    toDrawerItem: suspend (FilterListItem) -> DrawerItem,
    count: suspend (Filter) -> Int,
): List<DrawerItem> {
    var groupChildren: Set<Filter> = emptySet()
    return map { item ->
        when (item) {
            is ListGroupHeader -> {
                groupChildren = item.children.toSet()
                DrawerItem.Group(
                    title = item.group.name,
                    collapsed = item.group.collapsed,
                    count = if (item.group.collapsed) item.children.sumOf { count(it) } else 0,
                    accountUuid = item.accountUuid,
                    groupId = item.group.id,
                    canMoveUp = !item.isFirst,
                    canMoveDown = !item.isLast,
                    lists = item.children.mapNotNull { (it as? CaldavFilter)?.calendar?.uuid },
                )
            }
            else -> {
                val drawerItem = toDrawerItem(item)
                if (item in groupChildren && drawerItem is DrawerItem.Filter) {
                    drawerItem.copy(indented = true)
                } else {
                    groupChildren = emptySet()
                    drawerItem
                }
            }
        }
    }
}
