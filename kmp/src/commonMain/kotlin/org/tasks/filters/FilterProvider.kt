package org.tasks.filters

import jakarta.inject.Inject
import org.jetbrains.compose.resources.StringResource
import org.tasks.billing.PurchaseState
import org.tasks.compose.drawer.DrawerConfiguration
import org.tasks.data.LocationFilters
import org.tasks.data.NO_ORDER
import org.tasks.data.TagFilters
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.FilterDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.composeIcon
import org.tasks.data.composeTitle
import org.tasks.data.openTaskApp
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_LOCAL
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_OPENTASKS
import org.tasks.data.toLocationFilter
import org.tasks.data.toTagFilter
import org.tasks.filters.NavigationDrawerSubheader.SubheaderType
import org.tasks.TasksBuildConfig
import org.tasks.resources.getString
import org.tasks.themes.TasksIcons
import org.tasks.preferences.TasksPreferences
import org.tasks.preferences.TasksPreferences.Companion.showDebugFilters
import org.tasks.preferences.TasksPreferences.Companion.collapseDebug
import org.tasks.preferences.TasksPreferences.Companion.collapseFilters
import org.tasks.preferences.TasksPreferences.Companion.collapsePlaces
import org.tasks.preferences.TasksPreferences.Companion.collapseTags
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.drawer_filters
import tasks.kmp.generated.resources.drawer_local_lists
import tasks.kmp.generated.resources.drawer_places
import tasks.kmp.generated.resources.drawer_tags
import tasks.kmp.generated.resources.this_device_only

private fun CaldavAccount.drawerSubtitle(multipleTypes: Boolean): StringResource? = when {
    multipleTypes && isLocalList -> Res.string.this_device_only
    multipleTypes || isGoogleTasks || isTasksOrg -> composeTitle
    else -> null
}

class FilterProvider @Inject constructor(
    private val filterDao: FilterDao,
    private val tagDataDao: TagDataDao,
    private val caldavDao: CaldavDao,
    private val configuration: DrawerConfiguration,
    private val locationDao: LocationDao,
    private val taskDao: TaskDao,
    private val tasksPreferences: TasksPreferences,
    private val purchaseState: PurchaseState,
) {
    private val listGroups = ListGroupStore(tasksPreferences)

    suspend fun listPickerItems(): List<FilterListItem> {
        val accounts = caldavDao.getAccounts()
        val singleAccount = accounts.size == 1
        val signIn = signInAccount(accounts)
        val multipleTypes = multipleTypes(accounts, signIn)
        return signIn + accounts.flatMap { account ->
            caldavFilter(
                account = account,
                showCreate = true,
                forceExpand = singleAccount,
                hideCollapse = singleAccount,
                subtitle = account.drawerSubtitle(multipleTypes),
            )
        }
    }

    suspend fun drawerItems(): List<FilterListItem> =
        getAllFilters(showCreate = true, hideUnused = true, showSignIn = true, grouped = true)

    suspend fun allLists(): List<Filter> =
        caldavFilters(showCreate = false, forceExpand = true)
            .filterIsInstance<Filter>()

    suspend fun allFilters(): List<Filter> =
        getAllFilters(showCreate = false, hideUnused = false, forceExpand = true)
            .filterIsInstance<Filter>()

    suspend fun searchableFilters(): List<Filter> =
        FilterProvider(
            filterDao = filterDao,
            tagDataDao = tagDataDao,
            caldavDao = caldavDao,
            configuration = object : DrawerConfiguration {},
            locationDao = locationDao,
            taskDao = taskDao,
            tasksPreferences = tasksPreferences,
            purchaseState = purchaseState,
        ).allFilters()

    suspend fun filterPickerItems(): List<FilterListItem> =
            getAllFilters(showCreate = false, showCreateList = true, showSignIn = true)

    suspend fun wearableFilters(): List<FilterListItem> =
            getAllFilters(showCreate = false, forceExpand = true, hideUnused = true)

    /**
     * With the list groups, always unfolded, so they can be sorted by drag and drop
     * ([ListGroupDrag]). Accounts without groups: as before.
     */
    suspend fun drawerCustomizationItems(forceExpand: Boolean = false): List<FilterListItem> =
            getAllFilters(showBuiltIn = false, showCreate = true, forceExpand = forceExpand, grouped = true, unfoldGroups = true)

    private suspend fun getDebugFilters(): List<FilterListItem> =
            if (TasksBuildConfig.DEBUG && tasksPreferences.get(showDebugFilters, false)) {
                val collapsed = tasksPreferences.get(collapseDebug, false)
                val filters = listOf(
                    DebugFilters.getDirtyFilter(),
                    DebugFilters.getNoListFilter(),
                    DebugFilters.getNoTitleFilter(),
                    DebugFilters.getMissingListFilter(),
                    DebugFilters.getMissingAccountFilter(),
                    DebugFilters.getNoCreateDateFilter(),
                    DebugFilters.getNoModificationDateFilter(),
                    DebugFilters.getDeleted()
                )
                listOf(
                    NavigationDrawerSubheader(
                        "Debug",
                        false,
                        collapsed,
                        SubheaderType.PREFERENCE,
                        collapseDebug.name,
                        childCount = filters.size,
                    )
                )
                        .apply { if (collapsed) return this }
                        .plus(filters)

            } else {
                emptyList()
            }

    private suspend fun addFilters(
        showCreate: Boolean,
        showBuiltIn: Boolean,
        forceExpand: Boolean,
    ): List<FilterListItem> =
            if (!configuration.filtersEnabled) {
                emptyList()
            } else {
                val collapsed = !forceExpand && tasksPreferences.get(collapseFilters, false)
                val children = buildList<Filter> {
                    if (showBuiltIn) addAll(builtInFilters())
                    addAll(filterDao.getFilters().map(::CustomFilter).sort())
                }
                listOf(
                    NavigationDrawerSubheader(
                        getString(Res.string.drawer_filters),
                        false,
                        collapsed,
                        SubheaderType.PREFERENCE,
                        collapseFilters.name,
                        if (showCreate && configuration.canCreateFilters) REQUEST_NEW_FILTER else 0,
                        icon = TasksIcons.FILTER_LIST,
                        childCount = children.size,
                    )
                )
                        .apply { if (collapsed) return this }
                        .plus(children)
            }

    private suspend fun addTags(
        showCreate: Boolean,
        hideUnused: Boolean,
        forceExpand: Boolean,
    ): List<FilterListItem> =
            if (!configuration.tagsEnabled) {
                emptyList()
            } else {
                val collapsed = !forceExpand && tasksPreferences.get(collapseTags, false)
                val children = tagDataDao.getTagFilters()
                    .filterIf(hideUnused && configuration.hideUnusedTags) {
                        it.count > 0
                    }
                    .map(TagFilters::toTagFilter)
                    .sort()
                listOf(
                    NavigationDrawerSubheader(
                        getString(Res.string.drawer_tags),
                        false,
                        collapsed,
                        SubheaderType.PREFERENCE,
                        collapseTags.name,
                        if (showCreate && configuration.canCreateTags) REQUEST_NEW_TAGS else 0,
                        icon = TasksIcons.LABEL,
                        childCount = children.size,
                    )
                )
                        .apply { if (collapsed) return this }
                        .plus(children)
            }

    private suspend fun addPlaces(
        showCreate: Boolean,
        hideUnused: Boolean,
        forceExpand: Boolean,
    ): List<FilterListItem> =
            if (!configuration.placesEnabled) {
                emptyList()
            } else {
                val collapsed = !forceExpand && tasksPreferences.get(collapsePlaces, false)
                val children = locationDao.getPlaceFilters()
                    .filterIf(hideUnused && configuration.hideUnusedPlaces) {
                        it.count > 0
                    }
                    .map(LocationFilters::toLocationFilter)
                    .sort()
                listOf(
                    NavigationDrawerSubheader(
                        getString(Res.string.drawer_places),
                        false,
                        collapsed,
                        SubheaderType.PREFERENCE,
                        collapsePlaces.name,
                        if (showCreate && configuration.canCreatePlaces) REQUEST_NEW_PLACE else 0,
                        icon = TasksIcons.PLACE,
                        childCount = children.size,
                    )
                )
                        .apply { if (collapsed) return this }
                        .plus(children)
            }

    private suspend fun getAllFilters(
        showCreate: Boolean = true,
        showBuiltIn: Boolean = true,
        hideUnused: Boolean = false,
        forceExpand: Boolean = false,
        showCreateList: Boolean = showCreate,
        showSignIn: Boolean = false,
        grouped: Boolean = false,
        unfoldGroups: Boolean = false,
    ): List<FilterListItem> =
            if (showBuiltIn) {
                arrayListOf(MyTasksFilter.create())
            } else {
                ArrayList<FilterListItem>()
            }
                    .asSequence()
                    .plus(addFilters(showCreate, showBuiltIn, forceExpand))
                    .plus(addTags(showCreate, hideUnused, forceExpand))
                    .plus(addPlaces(showCreate, hideUnused, forceExpand))
                    .plus(caldavFilters(showCreateList, forceExpand, showSignIn, grouped, unfoldGroups))
                    .toList()
                    .plusAllIf(TasksBuildConfig.DEBUG) { getDebugFilters() }

    private suspend fun caldavFilters(
        showCreate: Boolean,
        forceExpand: Boolean,
        showSignIn: Boolean = false,
        grouped: Boolean = false,
        unfoldGroups: Boolean = false,
    ): List<FilterListItem> {
        val accounts = caldavDao.getAccounts()
        val signIn = if (showSignIn) signInAccount(accounts) else emptyList()
        val multipleTypes = multipleTypes(accounts, signIn)
        val calendarsByAccount = HashMap<String, Map<String, String?>>()
        return (signIn + accounts.flatMap { account ->
            caldavFilter(
                account = account,
                showCreate = showCreate,
                forceExpand = forceExpand,
                subtitle = account.drawerSubtitle(multipleTypes),
                grouped = grouped,
                unfoldGroups = unfoldGroups,
                calendarsByAccount = calendarsByAccount,
            )
        }).also {
            if (grouped) {
                listGroups.applyPending(calendarsByAccount)
                // The maps keep the drawer order of the lists (see caldavFilter).
                listGroups.prune(calendarsByAccount.mapValues { it.value.keys.toList() })
            }
        }
    }

    private fun signInAccount(accounts: List<CaldavAccount>): List<FilterListItem> =
            if (purchaseState.hasTasksSubscription && accounts.none { it.isTasksOrg }) {
                listOf(SignInPrompt)
            } else {
                emptyList()
            }

    private fun multipleTypes(
        accounts: List<CaldavAccount>,
        signIn: List<FilterListItem>,
    ): Boolean = accounts.distinctBy { it.composeTitle }.size + signIn.size > 1

    private suspend fun caldavFilter(
        account: CaldavAccount,
        showCreate: Boolean,
        forceExpand: Boolean,
        hideCollapse: Boolean = false,
        subtitle: StringResource? = null,
        grouped: Boolean = false,
        unfoldGroups: Boolean = false,
        calendarsByAccount: MutableMap<String, Map<String, String?>>? = null,
    ): List<FilterListItem> {
        val collapsed = !forceExpand && account.isCollapsed
        val children = caldavDao
            .getCaldavFilters(account.uuid!!)
            .map {
                CaldavFilter(
                    calendar = it.caldavCalendar,
                    account = account,
                    principals = it.principals,
                    count = it.count,
                )
            }
            .sort()
        calendarsByAccount?.put(
            account.uuid!!,
            children
                .mapNotNull { (it as? CaldavFilter)?.calendar }
                .filter { it.uuid != null }
                .associate { it.uuid!! to it.url }
        )
        val openTaskApp = if (account.accountType == TYPE_OPENTASKS) {
            account.openTaskApp
        } else {
            null
        }
        return listOf(
            NavigationDrawerSubheader(
                if (account.accountType == TYPE_LOCAL) {
                    account.name?.takeIf { it.isNotBlank() } ?: getString(Res.string.drawer_local_lists)
                } else {
                    account.name
                },
                account.error?.isNotBlank() ?: false,
                collapsed,
                when {
                    account.isTasksOrg -> SubheaderType.TASKS
                    else -> SubheaderType.CALDAV
                },
                account.id.toString(),
                if (showCreate
                    && (account.isLocalList || (account.lastSync > 0 && account.error.isNullOrBlank()))
                ) REQUEST_NEW_LIST else 0,
                accountIcon = account.composeIcon,
                childCount = children.size,
                openTaskApp = openTaskApp,
                collapsible = !hideCollapse,
                subtitle = subtitle,
            )
        )
            .apply { if (collapsed) return this }
            .plus(
                if (grouped) {
                    val groups = listGroups.get(account.uuid!!)
                    children.withListGroups(
                        account.uuid!!,
                        if (unfoldGroups) {
                            groups.copy(groups = groups.groups.map { it.copy(collapsed = false) })
                        } else {
                            groups
                        },
                    )
                } else {
                    children
                }
            )
    }

    private suspend fun builtInFilters(): List<Filter> {
        val filters: MutableList<Filter> = ArrayList()
        if (configuration.todayFilter) {
            filters.add(TodayFilter.create())
        }
        if (configuration.recentlyModifiedFilter) {
            filters.add(RecentlyModifiedFilter.create())
        }
        if (taskDao.snoozedReminders() > 0) {
            filters.add(SnoozedFilter.create())
        }
        if (taskDao.activeTimers() > 0) {
            filters.add(TimerFilter.create())
        }
        if (taskDao.hasNotifications() > 0) {
            filters.add(NotificationsFilter.create())
        }
        return filters
    }

    companion object {
        const val REQUEST_NEW_LIST = 10100
        const val REQUEST_NEW_TAGS = 10101
        const val REQUEST_NEW_PLACE = 10104
        const val REQUEST_NEW_FILTER = 101015
        private val COMPARATOR = Comparator<Filter> { f1, f2 ->
            when {
                f1.order == NO_ORDER && f2.order == NO_ORDER ->
                    AlphanumComparator.FILTER.compare(f1, f2)
                f1.order == NO_ORDER -> 1
                f2.order == NO_ORDER -> -1
                f1.order < f2.order -> -1
                f1.order > f2.order -> 1
                else -> AlphanumComparator.FILTER.compare(f1, f2)
            }
        }

        private fun List<Filter>.sort(): List<Filter> =
                if (all { it.order == NO_ORDER }) {
                    sortedWith(AlphanumComparator.FILTER)
                } else {
                    sortedWith(COMPARATOR)
                }

        private suspend fun <T> Collection<T>.plusAllIf(predicate: Boolean, item: suspend () -> Iterable<T>): List<T> =
                plus(if (predicate) item() else emptyList())

        private fun <T> Iterable<T>.filterIf(predicate: Boolean, predicate2: (T) -> Boolean): Iterable<T> =
                if (predicate) filter(predicate2) else this
    }
}
