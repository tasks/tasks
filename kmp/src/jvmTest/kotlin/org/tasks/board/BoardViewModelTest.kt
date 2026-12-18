package org.tasks.board

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import org.tasks.preferences.TasksPreferences
import org.tasks.analytics.Reporting
import org.tasks.analytics.AnalyticsEvents
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.lifecycle.ViewModelStore
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.tasks.time.startOfDay
import org.tasks.tasklist.SectionedDataSource
import org.tasks.data.TaskContainer
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.tasks.MainDispatcherRule
import org.tasks.TaskListTest
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.data.TaskSaver
import org.tasks.data.createDueDate
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_GOOGLE_TASKS
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Task
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.SearchFilter
import org.tasks.kmp.org.tasks.themes.ColorProvider
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.service.TaskCompleter
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.viewmodel.FakePurchaseState
import com.todoroo.astrid.core.SortHelper

class BoardViewModelTest : TaskListTest() {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private val taskSaver = TaskSaver(
        taskDao = taskDao,
        refreshBroadcaster = mock(),
        notifier = mock(),
        locationService = mock(),
        timerPlugin = mock(),
        backgroundWork = mock(),
        caldavDao = caldavDao,
    )

    private val completer = TaskCompleter(
        taskDao = taskDao,
        taskSaver = taskSaver,
        notifier = mock(),
        refreshBroadcaster = mock(),
        repeatTaskHelper = mock(),
        caldavDao = caldavDao,
        calendarHelper = mock(),
        completionDao = db.completionDao(),
        soundPlayer = mock(),
    )

    private val refreshBroadcaster: RefreshBroadcaster = mock()
    private val purchaseState = FakePurchaseState()
    private val reporting = RecordingReporting()

    private val googleFilter = CaldavFilter(
        calendar = CaldavCalendar(uuid = GOOGLE_LIST, account = GOOGLE_ACCOUNT),
        account = CaldavAccount(uuid = GOOGLE_ACCOUNT, accountType = TYPE_GOOGLE_TASKS),
    )

    private val viewModels = ViewModelStore()
    private val created = mutableListOf<BoardViewModel>()

    @After
    fun clearViewModels() {
        runBlocking {
            withTimeout(10_000) {
                created.forEach { it.viewModelScope.coroutineContext.job.children.toList().joinAll() }
            }
        }
        viewModels.clear()
    }

    private fun viewModel(
        manualSort: Boolean = false,
        filter: Filter = this.filter,
        refreshFlow: Flow<Unit> = emptyFlow(),
        preferences: DefaultQueryPreferences = DefaultQueryPreferences().apply {
            isManualSort = manualSort
            showCompleted = false
        },
    ) = BoardViewModel(
        filter = filter,
        taskDao = taskDao,
        taskSaver = taskSaver,
        taskCompleter = completer,
        caldavDao = caldavDao,
        googleTaskDao = db.googleTaskDao(),
        queryPreferences = preferences,
        refreshBroadcaster = refreshBroadcaster,
        purchaseState = purchaseState,
        reporting = reporting,
        formatHeaders = { values, _ -> values.associateWith { "header $it" } },
        refreshFlow = refreshFlow,
    ).also {
        created.add(it)
        viewModels.put("vm${viewModels.keys().size}", it)
    }

    private suspend fun BoardViewModel.await(
        predicate: (BoardViewModel.State) -> Boolean,
    ): BoardViewModel.State = withTimeout(5_000) { state.first { !it.loading && predicate(it) } }

    private suspend fun awaitTask(id: Long, predicate: (Task) -> Boolean): Task = withTimeout(5_000) {
        while (true) {
            taskDao.fetch(id)?.takeIf(predicate)?.let { return@withTimeout it }
            delay(10)
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private suspend fun awaitSaved(
        column: BoardColumn,
        titles: List<String>,
        filter: Filter = this.filter,
    ) {
        val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val viewModel = viewModel(manualSort = true, filter = filter, refreshFlow = refreshes)
        try {
            withTimeout(5_000) {
                while (viewModel.state.value.let { it.loading || it.titles(column) != titles }) {
                    refreshes.tryEmit(Unit)
                    delay(50)
                }
            }
        } finally {
            viewModel.viewModelScope.cancel()
        }
    }

    private fun BoardViewModel.State.titles(column: BoardColumn) = cards(column).map { it.task.title }

    private fun BoardViewModel.State.card(title: String) =
        columns.values.flatten().first { it.task.title == title }

    private suspend fun newGoogleTask(title: String): Task {
        val task = Task(title = title, remoteId = "uuid-$title")
        taskDao.createNew(task)
        db.googleTaskDao().insertAndShift(
            task = task,
            caldavTask = CaldavTask(task = task.id, calendar = GOOGLE_LIST, remoteId = "uuid-$title"),
            top = false,
        )
        return task
    }

    private suspend fun createGoogleList() {
        caldavDao.insert(CaldavAccount(uuid = GOOGLE_ACCOUNT, accountType = TYPE_GOOGLE_TASKS))
        caldavDao.insert(CaldavCalendar(uuid = GOOGLE_LIST, account = GOOGLE_ACCOUNT))
    }

    private suspend fun BoardViewModel.awaitIdle() =
        withTimeout(5_000) { viewModelScope.coroutineContext.job.children.toList().joinAll() }

    private suspend fun setStatus(task: Task, status: Int) {
        taskDao.update(task.copy(status = status), task)
    }

    @Test
    fun theTitleShowsTheListColorWithPro() = runBlocking {
        purchaseState.hasPro = true
        val filter = CaldavFilter(
            calendar = CaldavCalendar(uuid = CALENDAR, color = LIST_COLOR),
            account = CaldavAccount(uuid = "account"),
        )

        val state = viewModel(filter = filter).state.value

        assertEquals(LIST_COLOR, state.tint)
    }

    @Test
    fun theTitleShowsNoColorWithoutPro() = runBlocking {
        val filter = CaldavFilter(
            calendar = CaldavCalendar(uuid = CALENDAR, color = LIST_COLOR),
            account = CaldavAccount(uuid = "account"),
        )

        val state = viewModel(filter = filter).state.value

        assertEquals(0, state.tint)
    }

    @Test
    fun theTitleShowsAFreeColorWithoutPro() = runBlocking {
        val filter = CaldavFilter(
            calendar = CaldavCalendar(uuid = CALENDAR, color = ColorProvider.BLUE_500),
            account = CaldavAccount(uuid = "account"),
        )

        assertEquals(ColorProvider.BLUE_500, viewModel(filter = filter).state.value.tint)
    }

    @Test
    fun aListBoardColorsStickiesByPriority() = runBlocking {
        caldavDao.update(caldavDao.getCalendarByUuid(CALENDAR)!!.copy(color = LIST_COLOR))
        newTask("high", priority = Task.Priority.HIGH)
        newTask("none")

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertEquals(ColorProvider.prioritySeedColor(Task.Priority.HIGH), state.card("high").color)
        assertEquals(ColorProvider.prioritySeedColor(Task.Priority.NONE), state.card("none").color)
    }

    @Test
    fun aBoardGroupedByListColorsStickiesByPriority() = runBlocking {
        caldavDao.update(caldavDao.getCalendarByUuid(CALENDAR)!!.copy(color = LIST_COLOR))
        newTask("high", priority = Task.Priority.HIGH)
        val preferences = DefaultQueryPreferences().apply {
            showCompleted = false
            groupMode = SortHelper.SORT_LIST
        }

        val state = viewModel(filter = SearchFilter("search", "high"), preferences = preferences)
            .await { it.columns.isNotEmpty() }

        assertEquals(SortHelper.SORT_LIST, state.groupMode)
        assertEquals(ColorProvider.prioritySeedColor(Task.Priority.HIGH), state.card("high").color)
    }

    @Test
    fun groupingByListColorsTheHeadersByList() = runBlocking {
        purchaseState.hasPro = true
        val calendar = caldavDao.getCalendarByUuid(CALENDAR)!!
        caldavDao.update(calendar.copy(color = LIST_COLOR))
        newTask("task")
        val preferences = DefaultQueryPreferences().apply {
            showCompleted = false
            groupMode = SortHelper.SORT_LIST
        }

        val state = viewModel(filter = SearchFilter("search", "task"), preferences = preferences)
            .await { it.columns.isNotEmpty() }

        assertEquals(mapOf(calendar.id to LIST_COLOR), state.headerColors)
        assertEquals(calendar.id, state.header(state.card("task"), BoardColumn.TODO))
    }

    @Test
    fun groupingByListWithoutProLeavesPaidColorsOffTheHeaders() = runBlocking {
        val calendar = caldavDao.getCalendarByUuid(CALENDAR)!!
        caldavDao.update(calendar.copy(color = LIST_COLOR))
        newTask("task")
        val preferences = DefaultQueryPreferences().apply {
            showCompleted = false
            groupMode = SortHelper.SORT_LIST
        }

        val state = viewModel(filter = SearchFilter("search", "task"), preferences = preferences)
            .await { it.columns.isNotEmpty() }

        assertTrue(state.headerColors.isEmpty())
    }

    @Test
    fun groupingByListWithoutProKeepsFreeColorsOnTheHeaders() = runBlocking {
        val calendar = caldavDao.getCalendarByUuid(CALENDAR)!!
        caldavDao.update(calendar.copy(color = ColorProvider.BLUE_500))
        newTask("task")
        val preferences = DefaultQueryPreferences().apply {
            showCompleted = false
            groupMode = SortHelper.SORT_LIST
        }

        val state = viewModel(filter = SearchFilter("search", "task"), preferences = preferences)
            .await { it.columns.isNotEmpty() }

        assertEquals(mapOf(calendar.id to ColorProvider.BLUE_500), state.headerColors)
    }

    @Test
    fun otherGroupingsDoNotColorTheHeaders() = runBlocking {
        purchaseState.hasPro = true
        caldavDao.update(caldavDao.getCalendarByUuid(CALENDAR)!!.copy(color = LIST_COLOR))
        newTask("task")

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertTrue(state.headerColors.isEmpty())
    }

    @Test
    fun aCollapsedPileShowsTheTwoHighestHiddenPriorities() = runBlocking {
        val parent = newTask("parent", priority = Task.Priority.LOW)
        repeat(3) { newTask("high $it", parent = parent.id, priority = Task.Priority.HIGH) }
        repeat(5) { newTask("low $it", parent = parent.id, priority = Task.Priority.LOW) }
        val medium = newTask("medium", parent = parent.id, priority = Task.Priority.MEDIUM)
        newTask("nested medium", parent = medium.id, priority = Task.Priority.MEDIUM)
        repeat(3) { newTask("none $it", parent = parent.id) }
        taskDao.setCollapsed(listOf(parent.id), true)

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertEquals(
            listOf(Task.Priority.HIGH, Task.Priority.MEDIUM).map { ColorProvider.prioritySeedColor(it) },
            state.card("parent").pileColors,
        )
    }

    @Test
    fun aPileWithTwoPrioritiesShowsBoth() = runBlocking {
        val parent = newTask("parent")
        newTask("none", parent = parent.id)
        newTask("high", parent = parent.id, priority = Task.Priority.HIGH)
        newTask("another high", parent = parent.id, priority = Task.Priority.HIGH)
        taskDao.setCollapsed(listOf(parent.id), true)

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertEquals(
            listOf(Task.Priority.HIGH, Task.Priority.NONE).map { ColorProvider.prioritySeedColor(it) },
            state.card("parent").pileColors,
        )
    }

    @Test
    fun otherBoardsColorStickiesByList() = runBlocking {
        purchaseState.hasPro = true
        caldavDao.update(caldavDao.getCalendarByUuid(CALENDAR)!!.copy(color = LIST_COLOR))
        newTask("high", priority = Task.Priority.HIGH)

        val state = viewModel(filter = SearchFilter("search", "high")).await { it.columns.isNotEmpty() }

        assertEquals(LIST_COLOR, state.card("high").color)
    }

    @Test
    fun otherBoardsColorStickiesByPriorityWithoutPro() = runBlocking {
        caldavDao.update(caldavDao.getCalendarByUuid(CALENDAR)!!.copy(color = ColorProvider.BLUE_500))
        newTask("high", priority = Task.Priority.HIGH)

        val state = viewModel(filter = SearchFilter("search", "high")).await { it.columns.isNotEmpty() }

        assertEquals(ColorProvider.prioritySeedColor(Task.Priority.HIGH), state.card("high").color)
    }

    @Test
    fun groupsCardsBySortGroup() = runBlocking {
        newTask("tomorrow", dueDate = createDueDate(Task.URGENCY_SPECIFIC_DAY, currentTimeMillis() + DAY))
        newTask("next week", dueDate = createDueDate(Task.URGENCY_SPECIFIC_DAY, currentTimeMillis() + 7 * DAY))
        newTask("no date")

        val state = viewModel().await { it.columns.isNotEmpty() }
        val headers = state.cards(BoardColumn.TODO).map { state.header(it, BoardColumn.TODO) }

        assertEquals(SortHelper.SORT_DUE, state.groupMode)
        assertEquals(3, headers.distinct().size)
        headers.forEach { assertNotNull(state.headers[it]) }
    }

    @Test
    fun collapsedGroupsSurviveReloads() = runBlocking {
        newTask("tomorrow", dueDate = createDueDate(Task.URGENCY_SPECIFIC_DAY, currentTimeMillis() + DAY))
        val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val viewModel = viewModel(refreshFlow = refreshes)
        val state = viewModel.await { it.columns.isNotEmpty() }
        val header = state.header(state.card("tomorrow"), BoardColumn.TODO)!!

        viewModel.toggleGroup(BoardColumn.TODO, header)
        assertTrue(viewModel.state.value.isCollapsed(BoardColumn.TODO, header))
        assertFalse(viewModel.state.value.isCollapsed(BoardColumn.IN_PROGRESS, header))

        newTask("another")
        refreshes.tryEmit(Unit)
        viewModel.await { it.cards(BoardColumn.TODO).size == 2 }
        assertTrue(viewModel.state.value.isCollapsed(BoardColumn.TODO, header))

        viewModel.toggleGroup(BoardColumn.TODO, header)
        assertFalse(viewModel.state.value.isCollapsed(BoardColumn.TODO, header))
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun changingGroupModeExpandsGroups() = runBlocking {
        newTask("tomorrow", dueDate = createDueDate(Task.URGENCY_SPECIFIC_DAY, currentTimeMillis() + DAY))
        val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val preferences = DefaultQueryPreferences().apply { showCompleted = false }
        val viewModel = viewModel(refreshFlow = refreshes, preferences = preferences)
        val state = viewModel.await { it.columns.isNotEmpty() }
        viewModel.toggleGroup(BoardColumn.TODO, state.header(state.card("tomorrow"), BoardColumn.TODO)!!)

        preferences.groupMode = SortHelper.SORT_IMPORTANCE
        refreshes.tryEmit(Unit)

        assertTrue(viewModel.await { it.groupMode == SortHelper.SORT_IMPORTANCE }.collapsed.isEmpty())
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun liftedSubtaskUsesItsOwnGroup() = runBlocking {
        val nextWeek = createDueDate(Task.URGENCY_SPECIFIC_DAY, currentTimeMillis() + 7 * DAY)
        val tomorrow = createDueDate(Task.URGENCY_SPECIFIC_DAY, currentTimeMillis() + DAY)
        val parent = newTask("parent", dueDate = nextWeek)
        setStatus(newTask("child", parent = parent.id, dueDate = tomorrow), Task.Status.IN_PROCESS)
        setStatus(newTask("doing", dueDate = nextWeek), Task.Status.IN_PROCESS)

        val state = viewModel().await { it.cards(BoardColumn.IN_PROGRESS).size == 2 }

        assertEquals(
            listOf(
                SectionedDataSource.sectionHeader(tomorrow, SortHelper.SORT_DUE, state.startOfToday) to listOf("child"),
                SectionedDataSource.sectionHeader(nextWeek, SortHelper.SORT_DUE, state.startOfToday) to listOf("doing"),
            ),
            state.groups(BoardColumn.IN_PROGRESS).map { (header, cards) -> header to cards.map { it.task.title } },
        )
        state.groups(BoardColumn.IN_PROGRESS).forEach { (header, _) -> assertNotNull(state.headers[header]) }
    }

    @Test
    fun liftedSubtaskGoesToEndOfItsGroup() = runBlocking {
        val tomorrow = currentTimeMillis().startOfDay() + DAY
        val morning = createDueDate(Task.URGENCY_SPECIFIC_DAY_TIME, tomorrow + 9 * HOUR)
        val evening = createDueDate(Task.URGENCY_SPECIFIC_DAY_TIME, tomorrow + 17 * HOUR)
        val parent = newTask("parent", dueDate = morning)
        setStatus(newTask("child", parent = parent.id, dueDate = evening), Task.Status.IN_PROCESS)
        setStatus(newTask("doing", dueDate = evening), Task.Status.IN_PROCESS)

        val state = viewModel().await { it.cards(BoardColumn.IN_PROGRESS).size == 2 }

        assertEquals(
            listOf(listOf("doing", "child")),
            state.groups(BoardColumn.IN_PROGRESS).map { (_, cards) -> cards.map { it.task.title } },
        )
    }

    @Test
    fun groupsFollowGroupDirection() {
        fun card(id: Long, sortGroup: Long) =
            BoardCard(TaskContainer(task = Task(id = id, title = "$id"), sortGroup = sortGroup), color = 0)
        val today = currentTimeMillis().startOfDay()
        val state = BoardViewModel.State(
            title = "",
            columns = mapOf(BoardColumn.TODO to listOf(card(1, 0), card(2, today + DAY), card(3, today - DAY))),
            groupMode = SortHelper.SORT_DUE,
            startOfToday = today,
        )
        fun BoardViewModel.State.ids() = groups(BoardColumn.TODO).map { (_, cards) -> cards.single().id }

        assertEquals(listOf(3L, 2L, 1L), state.ids())
        assertEquals(listOf(1L, 2L, 3L), state.copy(groupAscending = false).ids())
        assertEquals(listOf(null to state.cards(BoardColumn.TODO)), state.copy(groupMode = null).groups(BoardColumn.TODO))
    }

    @Test
    fun manualSortHasNoGroups() = runBlocking {
        newTask("tomorrow", dueDate = createDueDate(Task.URGENCY_SPECIFIC_DAY, currentTimeMillis() + DAY))

        val state = viewModel(manualSort = true).await { it.columns.isNotEmpty() }

        assertNull(state.groupMode)
        assertNull(state.header(state.card("tomorrow"), BoardColumn.TODO))
    }

    @Test
    fun doneColumnHasNoGroups() = runBlocking {
        newTask("done", completed = true, dueDate = createDueDate(Task.URGENCY_SPECIFIC_DAY, currentTimeMillis() + DAY))

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertNull(state.header(state.card("done"), BoardColumn.DONE))
    }

    @Test
    fun splitsTasksIntoColumns() = runBlocking {
        newTask("todo")
        setStatus(newTask("doing"), Task.Status.IN_PROCESS)
        newTask("done", completed = true)
        setStatus(newTask("cancelled"), Task.Status.CANCELLED)

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertEquals(setOf("todo", "cancelled"), state.titles(BoardColumn.TODO).toSet())
        assertEquals(listOf("doing"), state.titles(BoardColumn.IN_PROGRESS))
        assertEquals(listOf("done"), state.titles(BoardColumn.DONE))
    }

    @Test
    fun nestsSubtasksUnderParent() = runBlocking {
        val parent = newTask("parent")
        newTask("child", parent = parent.id)

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertEquals(listOf("parent"), state.titles(BoardColumn.TODO))
        assertEquals(listOf("child"), state.card("parent").subtasks.map { it.task.title })
        assertTrue(state.card("parent").subtasksExpanded)
    }

    @Test
    fun toggleCollapsesSubtasks() = runBlocking {
        val parent = newTask("parent")
        newTask("child", parent = parent.id)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.toggleSubtasks(state.card("parent"))

        val collapsed = viewModel.await { it.card("parent").subtasks.isEmpty() }
        assertFalse(collapsed.card("parent").subtasksExpanded)
        assertEquals(1, collapsed.card("parent").subtaskCount)
    }

    @Test
    fun dropInProgressUncompletesAndSetsStatus() = runBlocking {
        val task = newTask("done", completed = true)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("done"), BoardColumn.IN_PROGRESS, null, null))

        val updated = awaitTask(task.id) { !it.isCompleted }
        assertFalse(updated.isCompleted)
        assertEquals(Task.Status.IN_PROCESS, updated.status)
    }

    @Test
    fun dropDoneCompletesAndRemembersStatus() = runBlocking {
        val task = newTask("doing")
        setStatus(task, Task.Status.IN_PROCESS)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("doing"), BoardColumn.DONE, null, null))

        val updated = awaitTask(task.id) { it.isCompleted }
        assertTrue(updated.isCompleted)
        assertEquals(Task.Status.IN_PROCESS, updated.status)
    }

    @Test
    fun droppingIntoDoneReportsACompletionFromTheBoard() = runBlocking {
        val task = newTask("doing")
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("doing"), BoardColumn.DONE, null, null))

        awaitTask(task.id) { it.isCompleted }
        withTimeout(5_000) { while (reporting.completed.isEmpty()) delay(10) }
        assertEquals(listOf(AnalyticsEvents.SOURCE_BOARD), reporting.completed.toList())
    }

    @Test
    fun droppingIntoInProgressReportsNoCompletion() = runBlocking {
        val task = newTask("todo")
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("todo"), BoardColumn.IN_PROGRESS, null, null))

        awaitTask(task.id) { it.status == Task.Status.IN_PROCESS }
        assertTrue(reporting.completed.isEmpty())
    }

    @Test
    fun fullSpaceRequestsAreReported() {
        val viewModel = viewModel()

        viewModel.onFullSpaceRequested(true)
        viewModel.onFullSpaceRequested(false)

        assertEquals(
            listOf(
                AnalyticsEvents.BOARD_FULL_SPACE to mapOf<String, Any>(AnalyticsEvents.PARAM_STATE to AnalyticsEvents.STATE_ENTER),
                AnalyticsEvents.BOARD_FULL_SPACE to mapOf<String, Any>(AnalyticsEvents.PARAM_STATE to AnalyticsEvents.STATE_EXIT),
            ),
            reporting.events.toList(),
        )
    }

    @Test
    fun dropTodoClearsStatus() = runBlocking {
        val task = newTask("doing")
        setStatus(task, Task.Status.IN_PROCESS)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("doing"), BoardColumn.TODO, null, null))

        assertEquals(Task.Status.NEEDS_ACTION, awaitTask(task.id) { it.status == Task.Status.NEEDS_ACTION }.status)
    }

    @Test
    fun reordersWithinColumnInManualSort() = runBlocking {
        newTask("a")
        newTask("b")
        newTask("c")
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.TODO) == listOf("a", "b", "c") }
        assertTrue(state.canReorder)

        viewModel.onDrop(BoardDrop(state.card("c"), BoardColumn.TODO, null, state.card("a")))

        awaitSaved(BoardColumn.TODO, listOf("c", "a", "b"))
    }

    private fun manualSubtasks() = DefaultQueryPreferences().apply {
        subtaskMode = SortHelper.SORT_MANUAL
        showCompleted = false
    }

    private fun BoardViewModel.State.subtask(title: String) =
        columns.values.flatten().flatMap { it.subtasks }.first { it.task.title == title }

    private fun BoardViewModel.State.subtaskTitles(parent: String) =
        card(parent).subtasks.map { it.task.title }

    @Test
    fun reordersSubtasksWhenSubtaskSortIsManual() = runBlocking {
        val parent = newTask("parent")
        newTask("a", parent = parent.id)
        newTask("b", parent = parent.id)
        newTask("c", parent = parent.id)
        val viewModel = viewModel(preferences = manualSubtasks())
        val state = viewModel.await { it.subtaskTitles("parent") == listOf("a", "b", "c") }
        assertTrue(state.canReorderSubtasks)

        viewModel.onDrop(
            BoardDrop(state.subtask("c"), BoardColumn.TODO, null, null, subtaskSlot = SubtaskSlot(state.subtask("a").id))
        )

        val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val reloaded = viewModel(preferences = manualSubtasks(), refreshFlow = refreshes)
        try {
            withTimeout(5_000) {
                while (reloaded.state.value.let { it.loading || it.subtaskTitles("parent") != listOf("c", "a", "b") }) {
                    refreshes.tryEmit(Unit)
                    delay(50)
                }
            }
        } finally {
            reloaded.viewModelScope.cancel()
        }
    }

    @Test
    fun subtaskDropIsIgnoredWithoutManualSubtaskSort() = runBlocking {
        val parent = newTask("parent")
        val a = newTask("a", parent = parent.id)
        newTask("b", parent = parent.id)
        val viewModel = viewModel(
            preferences = DefaultQueryPreferences().apply {
                subtaskMode = SortHelper.SORT_ALPHA
                showCompleted = false
            },
        )
        val state = viewModel.await { it.subtaskTitles("parent").size == 2 }
        assertFalse(state.canReorderSubtasks)
        val shown = state.subtaskTitles("parent")
        val order = taskDao.fetch(a.id)!!.order

        viewModel.onDrop(
            BoardDrop(state.subtask("b"), BoardColumn.TODO, null, null, subtaskSlot = SubtaskSlot(a.id))
        )
        viewModel.awaitIdle()

        assertEquals(order, taskDao.fetch(a.id)!!.order)
        assertEquals(shown, viewModel.state.value.subtaskTitles("parent"))
    }

    @Test
    fun siblingsAroundSkipDeeperSubtasksAndCousins() {
        fun card(id: Long, level: Int) = BoardCard(TaskContainer(task = Task(id = id)), color = 0, level = level)
        val root = card(1, 0).copy(
            subtasks = listOf(card(2, 1), card(3, 2), card(4, 1), card(5, 2), card(6, 1)),
        )

        assertEquals(listOf(2L) to listOf(6L), listOf(root).siblingsAround(4))
        assertEquals(listOf(4L, 2L) to emptyList<Long>(), listOf(root).siblingsAround(6))
        assertEquals(emptyList<Long>() to emptyList<Long>(), listOf(root).siblingsAround(3))
        assertEquals(null, listOf(root).siblingsAround(99))
    }

    @Test
    fun googlePositionMatchesItsNeighbors() {
        assertEquals(5L, googlePosition(current = 2, previous = 5, next = 6))
        assertEquals(3L, googlePosition(current = 7, previous = 2, next = 3))
        assertEquals(0L, googlePosition(current = 3, previous = null, next = 0))
        assertEquals(null, googlePosition(current = 3, previous = 2, next = 4))
        assertEquals(null, googlePosition(current = 3, previous = null, next = null))
    }

    @Test
    fun reorderingParentLeavesSubtasksInOtherColumns() = runBlocking {
        newTask("a")
        val parent = newTask("parent")
        val child = newTask("child", parent = parent.id)
        setStatus(child, Task.Status.IN_PROCESS)
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.TODO) == listOf("a", "parent") }

        viewModel.onDrop(BoardDrop(state.card("parent"), BoardColumn.TODO, null, state.card("a")))

        awaitSaved(BoardColumn.TODO, listOf("parent", "a"))
        assertEquals(Task.Status.IN_PROCESS, taskDao.fetch(child.id)!!.status)
    }

    @Test
    fun reordersAcrossColumnsInManualSort() = runBlocking {
        newTask("a")
        setStatus(newTask("b"), Task.Status.IN_PROCESS)
        setStatus(newTask("c"), Task.Status.IN_PROCESS)
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.IN_PROGRESS) == listOf("b", "c") }

        viewModel.onDrop(BoardDrop(state.card("a"), BoardColumn.IN_PROGRESS, state.card("b"), state.card("c")))

        awaitSaved(BoardColumn.IN_PROGRESS, listOf("b", "a", "c"))
    }

    @Test
    fun ignoresPositionWithoutManualSort() = runBlocking {
        newTask("a")
        newTask("b")
        val c = newTask("c")
        setStatus(c, Task.Status.IN_PROCESS)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }
        assertFalse(state.canReorder)

        viewModel.onDrop(BoardDrop(state.card("c"), BoardColumn.TODO, null, state.card("a")))

        awaitTask(c.id) { it.status == Task.Status.NEEDS_ACTION }
        assertEquals(listOf("a", "b", "c"), viewModel(manualSort = true).await { true }.titles(BoardColumn.TODO))
    }

    @Test
    fun sameColumnDropWithoutManualSortIsIgnored() = runBlocking {
        newTask("a")
        newTask("b")
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("b"), BoardColumn.TODO, null, state.card("a")))

        assertEquals(state, viewModel.state.value)
    }

    @Test
    fun rapidDropsUseFreshPositions() = runBlocking {
        newTask("a")
        newTask("b")
        newTask("c")
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.TODO) == listOf("a", "b", "c") }

        viewModel.onDrop(BoardDrop(state.card("c"), BoardColumn.TODO, null, state.card("a")))
        val moved = viewModel.state.value
        viewModel.onDrop(BoardDrop(moved.card("b"), BoardColumn.TODO, null, moved.card("c")))

        awaitSaved(BoardColumn.TODO, listOf("b", "c", "a"))
    }

    @Test
    fun subtaskNeighbourDoesNotPositionRootTask() = runBlocking {
        newTask("x")
        val parent = newTask("parent")
        setStatus(newTask("sub", parent = parent.id), Task.Status.IN_PROCESS)
        val a = newTask("a")
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.IN_PROGRESS) == listOf("sub") }

        viewModel.onDrop(BoardDrop(state.card("a"), BoardColumn.IN_PROGRESS, state.card("sub"), null))

        awaitTask(a.id) { it.status == Task.Status.IN_PROCESS }
        assertEquals(
            listOf("sub", "a"),
            viewModel(manualSort = true).await { true }.titles(BoardColumn.IN_PROGRESS),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun dropMovesCardBeforeWriting() = runBlocking {
        newTask("a")
        setStatus(newTask("b"), Task.Status.IN_PROCESS)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }
        val main = Dispatchers.Default.limitedParallelism(1)
        Dispatchers.setMain(main)

        val moved = withContext(main) {
            viewModel.onDrop(BoardDrop(state.card("a"), BoardColumn.IN_PROGRESS, state.card("b"), null))
            viewModel.state.value
        }
        assertEquals(emptyList<String>(), moved.titles(BoardColumn.TODO))
        assertEquals(listOf("b", "a"), moved.titles(BoardColumn.IN_PROGRESS))
        assertEquals(BoardColumn.IN_PROGRESS, moved.card("a").task.task.boardColumn())
        awaitTask(moved.card("a").id) { it.status == Task.Status.IN_PROCESS }
        Unit
    }

    @Test
    fun withDropInsertsBeforeNext() {
        val a = BoardCard(org.tasks.data.TaskContainer(Task(id = 1, title = "a")), 0)
        val b = BoardCard(org.tasks.data.TaskContainer(Task(id = 2, title = "b", status = Task.Status.IN_PROCESS)), 0)
        val c = BoardCard(org.tasks.data.TaskContainer(Task(id = 3, title = "c", status = Task.Status.IN_PROCESS)), 0)
        val columns = mapOf(BoardColumn.TODO to listOf(a), BoardColumn.IN_PROGRESS to listOf(b, c))

        val result = columns.withDrop(BoardDrop(a, BoardColumn.IN_PROGRESS, b, c))

        assertEquals(listOf("b", "a", "c"), result.getValue(BoardColumn.IN_PROGRESS).map { it.task.title })
        assertEquals(BoardColumn.IN_PROGRESS, result.getValue(BoardColumn.IN_PROGRESS)[1].task.task.boardColumn())
    }

    @Test
    fun withDropNestsSubtaskUnderParent() {
        val parent = BoardCard(org.tasks.data.TaskContainer(Task(id = 1, title = "parent")), 0)
        val first = BoardCard(org.tasks.data.TaskContainer(Task(id = 2, title = "first", parent = 1)), 0, level = 1)
        val third = BoardCard(org.tasks.data.TaskContainer(Task(id = 4, title = "third", parent = 1)), 0, level = 1)
        val second = BoardCard(
            org.tasks.data.TaskContainer(Task(id = 3, title = "second", parent = 1, status = Task.Status.IN_PROCESS)),
            0,
        )
        val columns = mapOf(
            BoardColumn.TODO to listOf(parent.copy(subtasks = listOf(first, third), subtaskCount = 2)),
            BoardColumn.IN_PROGRESS to listOf(second),
        )
        val order = mapOf(1L to 0, 2L to 1, 3L to 2, 4L to 3)

        val result = columns.withDrop(BoardDrop(second, BoardColumn.TODO, null, null), order)

        val todo = result.getValue(BoardColumn.TODO)
        assertEquals(listOf("parent"), todo.map { it.task.title })
        assertEquals(listOf("first", "second", "third"), todo[0].subtasks.map { it.task.title })
        assertEquals(1, todo[0].subtasks[1].level)
        assertEquals(3, todo[0].subtaskCount)
        assertEquals(BoardColumn.TODO, todo[0].subtasks[1].task.task.boardColumn())
        assertEquals(emptyList<BoardCard>(), result.getValue(BoardColumn.IN_PROGRESS))
    }

    @Test
    fun withDropCountsNestedSubtaskInEveryAncestor() {
        val root = BoardCard(org.tasks.data.TaskContainer(Task(id = 1, title = "root")), 0)
        val parent = BoardCard(org.tasks.data.TaskContainer(Task(id = 2, title = "parent", parent = 1)), 0, level = 1)
        val sibling = BoardCard(org.tasks.data.TaskContainer(Task(id = 3, title = "sibling", parent = 1)), 0, level = 1)
        val child = BoardCard(
            org.tasks.data.TaskContainer(Task(id = 4, title = "child", parent = 2, status = Task.Status.IN_PROCESS)),
            0,
            subtaskCount = 1,
            subtasks = listOf(
                BoardCard(
                    org.tasks.data.TaskContainer(Task(id = 5, title = "grandchild", parent = 4, status = Task.Status.IN_PROCESS)),
                    0,
                    level = 1,
                )
            ),
        )
        val columns = mapOf(
            BoardColumn.TODO to listOf(root.copy(subtasks = listOf(parent, sibling), subtaskCount = 2)),
            BoardColumn.IN_PROGRESS to listOf(child),
        )

        val result = columns.withDrop(BoardDrop(child, BoardColumn.TODO, null, null, child.subtasks))

        val todo = result.getValue(BoardColumn.TODO).single()
        assertEquals(listOf("parent", "child", "grandchild", "sibling"), todo.subtasks.map { it.task.title })
        assertEquals(listOf(1, 2, 3, 1), todo.subtasks.map { it.level })
        assertEquals(4, todo.subtaskCount)
        assertEquals(listOf(2, 1, 0, 0), todo.subtasks.map { it.subtaskCount })
    }

    @Test
    fun droppingSubtaskBackIntoParentsColumnNestsIt() = runBlocking {
        val parent = newTask("parent")
        val child = newTask("child", parent = parent.id)
        setStatus(child, Task.Status.IN_PROCESS)
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.IN_PROGRESS) == listOf("child") }

        viewModel.onDrop(BoardDrop(state.card("child"), BoardColumn.TODO, state.card("parent"), null))

        val nested = viewModel.state.value
        assertEquals(listOf("parent"), nested.titles(BoardColumn.TODO))
        assertEquals(listOf("child"), nested.card("parent").subtasks.map { it.task.title })
        assertEquals(1, nested.card("parent").subtaskCount)
        awaitTask(child.id) { it.status == Task.Status.NEEDS_ACTION }
        Unit
    }

    @Test
    fun withDropKeepsSubtaskTopLevelUnderCollapsedParent() {
        val parent = BoardCard(org.tasks.data.TaskContainer(Task(id = 1, title = "parent", isCollapsed = true)), 0)
        val child = BoardCard(
            org.tasks.data.TaskContainer(Task(id = 2, title = "child", parent = 1, status = Task.Status.IN_PROCESS)),
            0,
        )
        val columns = mapOf(BoardColumn.TODO to listOf(parent), BoardColumn.IN_PROGRESS to listOf(child))

        val result = columns.withDrop(BoardDrop(child, BoardColumn.TODO, parent, null))

        assertEquals(listOf("parent", "child"), result.getValue(BoardColumn.TODO).map { it.task.title })
    }

    @Test
    fun withDropPutsDoneOnTop() {
        val a = BoardCard(org.tasks.data.TaskContainer(Task(id = 1, title = "a")), 0)
        val b = BoardCard(org.tasks.data.TaskContainer(Task(id = 2, title = "b", completionDate = 1)), 0)
        val c = BoardCard(org.tasks.data.TaskContainer(Task(id = 3, title = "c", completionDate = 1)), 0)
        val columns = mapOf(BoardColumn.TODO to listOf(a), BoardColumn.DONE to listOf(b, c))

        val result = columns.withDrop(BoardDrop(a, BoardColumn.DONE, b, c))

        assertEquals(listOf("a", "b", "c"), result.getValue(BoardColumn.DONE).map { it.task.title })
        assertTrue(result.getValue(BoardColumn.DONE)[0].task.task.isCompleted)
    }

    @Test
    fun doneIsSortedByCompletionDateNewestFirst() = runBlocking {
        listOf("old" to 1_000L, "new" to 3_000L, "mid" to 2_000L).forEach { (title, completed) ->
            val task = newTask(title)
            taskDao.update(task.copy(completionDate = completed), task)
        }

        val state = viewModel(manualSort = true).await { it.cards(BoardColumn.DONE).size == 3 }

        assertEquals(listOf("new", "mid", "old"), state.titles(BoardColumn.DONE))
    }

    @Test
    fun reorderWithinDoneIsIgnored() = runBlocking {
        val a = newTask("a")
        taskDao.update(a.copy(completionDate = 1_000L), a)
        val b = newTask("b")
        taskDao.update(b.copy(completionDate = 2_000L), b)
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.DONE) == listOf("b", "a") }

        viewModel.onDrop(BoardDrop(state.card("a"), BoardColumn.DONE, null, state.card("b")))

        assertEquals(state, viewModel.state.value)
    }

    @Test
    fun dropIntoDoneKeepsManualPosition() = runBlocking {
        val tasks = listOf(newTask("a"), newTask("b"), newTask("c"))
        val done = newTask("done")
        taskDao.update(done.copy(completionDate = 1_000L), done)
        val orders = tasks.map { taskDao.fetch(it.id)!!.order }
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.TODO) == listOf("a", "b", "c") }

        viewModel.onDrop(BoardDrop(state.card("c"), BoardColumn.DONE, null, state.card("done")))

        assertEquals(listOf("c", "done"), viewModel.state.value.titles(BoardColumn.DONE))
        viewModel.awaitIdle()
        assertTrue(taskDao.fetch(tasks[2].id)!!.isCompleted)
        assertEquals(orders, tasks.map { taskDao.fetch(it.id)!!.order })
        assertEquals(listOf("c", "done"), viewModel.state.value.titles(BoardColumn.DONE))
    }

    @Test
    fun failedReorderStillChangesColumn() = runBlocking {
        createGoogleList()
        newGoogleTask("a")
        setStatus(newGoogleTask("b"), Task.Status.IN_PROCESS)
        val c = newGoogleTask("c")
        val viewModel = viewModel(manualSort = true, filter = googleFilter)
        val state = viewModel.await { it.titles(BoardColumn.IN_PROGRESS) == listOf("b") }
        taskDao.fetch(c.id)!!.let { taskDao.update(it.copy(order = null), it) }

        viewModel.onDrop(BoardDrop(state.card("c"), BoardColumn.IN_PROGRESS, null, state.card("b")))

        assertEquals(Task.Status.IN_PROCESS, awaitTask(c.id) { it.status == Task.Status.IN_PROCESS }.status)
    }

    @Test
    fun movingSubtasksBroadcastsOnce() = runBlocking {
        val parent = newTask("parent")
        newTask("a", parent = parent.id)
        newTask("b", parent = parent.id)
        val viewModel = viewModel()
        val state = viewModel.await { it.card("parent").subtasks.size == 2 }

        viewModel.onDrop(BoardDrop(state.card("parent"), BoardColumn.IN_PROGRESS, null, null))

        viewModel.awaitIdle()
        verify(refreshBroadcaster, times(1)).broadcastRefresh()
        assertEquals(listOf("a", "b"), viewModel.state.value.card("parent").subtasks.map { it.task.title })
    }

    @Test
    fun droppingParentInDoneCompletesSubtasks() = runBlocking {
        val parent = newTask("parent")
        val child = newTask("child", parent = parent.id)
        val viewModel = viewModel()
        val state = viewModel.await { it.card("parent").subtasks.size == 1 }

        viewModel.onDrop(BoardDrop(state.card("parent"), BoardColumn.DONE, null, null))

        viewModel.awaitIdle()
        assertTrue(taskDao.fetch(child.id)!!.isCompleted)
    }

    @Test
    fun subtaskInAnotherColumnStandsAlone() = runBlocking {
        val parent = newTask("parent")
        setStatus(newTask("child", parent = parent.id), Task.Status.IN_PROCESS)

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertEquals(listOf("parent"), state.titles(BoardColumn.TODO))
        assertEquals(emptyList<BoardCard>(), state.card("parent").subtasks)
        assertEquals(listOf("child"), state.titles(BoardColumn.IN_PROGRESS))
        assertTrue(state.card("child").isSubtask)
    }

    @Test
    fun draggingSubtaskCarriesItsSubtasks() = runBlocking {
        val parent = newTask("parent")
        val child = newTask("child", parent = parent.id)
        val grandchild = newTask("grandchild", parent = child.id)
        val viewModel = viewModel()
        val state = viewModel.await { it.card("parent").subtasks.size == 2 }
        val subtasks = state.card("parent").subtasks
        val index = subtasks.indexOfFirst { it.task.title == "child" }

        viewModel.onDrop(
            BoardDrop(subtasks[index], BoardColumn.IN_PROGRESS, null, null, subtasks.carriedBy(index))
        )

        val moved = viewModel.state.value
        assertEquals(listOf("child"), moved.titles(BoardColumn.IN_PROGRESS))
        assertEquals(listOf("grandchild"), moved.card("child").subtasks.map { it.task.title })
        assertEquals(emptyList<BoardCard>(), moved.card("parent").subtasks)
        assertEquals(Task.Status.IN_PROCESS, awaitTask(grandchild.id) { it.status == Task.Status.IN_PROCESS }.status)
        val saved = awaitTask(child.id) { it.status == Task.Status.IN_PROCESS }
        assertEquals(parent.id, saved.parent)
        awaitSaved(BoardColumn.IN_PROGRESS, listOf("child"))
    }

    @Test
    fun parentOnlyCountsSubtasksInItsColumn() = runBlocking {
        val parent = newTask("parent")
        newTask("todo child", parent = parent.id)
        setStatus(newTask("doing child", parent = parent.id), Task.Status.IN_PROCESS)

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertEquals(1, state.card("parent").subtaskCount)
        assertEquals(listOf("todo child"), state.card("parent").subtasks.map { it.task.title })
    }

    @Test
    fun parentWithAllSubtasksElsewhereShowsNone() = runBlocking {
        val parent = newTask("parent")
        setStatus(newTask("a", parent = parent.id), Task.Status.IN_PROCESS)
        setStatus(newTask("b", parent = parent.id), Task.Status.IN_PROCESS)

        val state = viewModel().await { it.columns.isNotEmpty() }

        assertEquals(0, state.card("parent").subtaskCount)
        assertFalse(state.card("parent").subtasksExpanded)
        assertEquals(listOf("a", "b"), state.titles(BoardColumn.IN_PROGRESS))
    }

    @Test
    fun collapsingParentKeepsSubtasksInOtherColumns() = runBlocking {
        val parent = newTask("parent")
        newTask("todo child", parent = parent.id)
        setStatus(newTask("doing child", parent = parent.id), Task.Status.IN_PROCESS)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.toggleSubtasks(state.card("parent"))

        val collapsed = viewModel.await { it.card("parent").subtasks.isEmpty() }
        assertEquals(1, collapsed.card("parent").subtaskCount)
        assertEquals(listOf("doing child"), collapsed.titles(BoardColumn.IN_PROGRESS))
    }

    @Test
    fun draggingCollapsedSubtaskMovesHiddenDescendants() = runBlocking {
        val parent = newTask("parent")
        val child = newTask("child", parent = parent.id)
        val grandchild = newTask("grandchild", parent = child.id)
        taskDao.setCollapsed(listOf(child.id), true)
        val viewModel = viewModel()
        val state = viewModel.await { it.card("parent").subtasks.size == 1 }
        val subtask = state.card("parent").subtasks.single()

        viewModel.onDrop(BoardDrop(subtask, BoardColumn.IN_PROGRESS, null, null, emptyList()))

        assertEquals(Task.Status.IN_PROCESS, awaitTask(grandchild.id) { it.status == Task.Status.IN_PROCESS }.status)
        assertEquals(0, viewModel.state.value.card("parent").subtaskCount)
    }

    @Test
    fun droppingSubtaskInItsOwnColumnIsIgnored() = runBlocking {
        val parent = newTask("parent")
        newTask("child", parent = parent.id)
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.columns.isNotEmpty() }
        val child = state.card("parent").subtasks.single()

        viewModel.onDrop(BoardDrop(child, BoardColumn.TODO, state.card("parent"), null))

        assertEquals(state, viewModel.state.value)
    }

    @Test
    fun subtaskOfCompletedParentCannotLeaveDone() = runBlocking {
        val parent = newTask("parent", completed = true)
        val child = newTask("child", parent = parent.id, completed = true)
        val viewModel = viewModel()
        val state = viewModel.await { it.titles(BoardColumn.DONE) == listOf("parent") }
        val subtask = state.card("parent").subtasks.single()
        assertFalse(state.canDrag(subtask))

        viewModel.onDrop(BoardDrop(subtask, BoardColumn.TODO, null, null))

        assertEquals(state, viewModel.state.value)
        assertTrue(taskDao.fetch(child.id)!!.isCompleted)
    }

    @Test
    fun readOnlySubtaskStaysWhenParentMoves() = runBlocking {
        val parent = newTask("parent")
        val child = newTask("child", parent = parent.id)
        taskDao.update(child.copy(readOnly = true), child)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("parent"), BoardColumn.IN_PROGRESS, null, null))

        withTimeout(5_000) { viewModel.viewModelScope.coroutineContext.job.children.toList().joinAll() }
        assertEquals(Task.Status.IN_PROCESS, taskDao.fetch(parent.id)!!.status)
        assertEquals(Task.Status.NEEDS_ACTION, taskDao.fetch(child.id)!!.status)
    }

    @Test
    fun reorderBroadcastsRefresh() = runBlocking {
        newTask("a")
        newTask("b")
        val viewModel = viewModel(manualSort = true)
        val state = viewModel.await { it.titles(BoardColumn.TODO) == listOf("a", "b") }

        viewModel.onDrop(BoardDrop(state.card("b"), BoardColumn.TODO, null, state.card("a")))

        viewModel.awaitIdle()
        verify(refreshBroadcaster, atLeastOnce()).broadcastRefresh()
    }

    @Test
    fun columnChangeWithoutReorderDoesNotBroadcastFromBoard() = runBlocking {
        newTask("a")
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("a"), BoardColumn.IN_PROGRESS, null, null))

        viewModel.awaitIdle()
        verify(refreshBroadcaster, never()).broadcastRefresh()
    }

    @Test
    fun googleDropIntoEmptyColumnKeepsPosition() = runBlocking {
        createGoogleList()
        newGoogleTask("a")
        newGoogleTask("b")
        newGoogleTask("c")
        val viewModel = viewModel(manualSort = true, filter = googleFilter)
        val state = viewModel.await { it.titles(BoardColumn.TODO) == listOf("a", "b", "c") }

        viewModel.onDrop(BoardDrop(state.card("c"), BoardColumn.IN_PROGRESS, null, null))

        viewModel.awaitIdle()
        assertEquals(listOf(0L, 1L, 2L), listOf("a", "b", "c").map { title ->
            taskDao.fetch(state.card(title).id)!!.order
        })
        verify(refreshBroadcaster, never()).broadcastRefresh()
    }

    @Test
    fun googleDropAtTopOfColumnMovesUpBeforeNext() = runBlocking {
        createGoogleList()
        newGoogleTask("a")
        setStatus(newGoogleTask("b"), Task.Status.IN_PROCESS)
        newGoogleTask("c")
        val viewModel = viewModel(manualSort = true, filter = googleFilter)
        val state = viewModel.await { it.titles(BoardColumn.IN_PROGRESS) == listOf("b") }

        viewModel.onDrop(BoardDrop(state.card("c"), BoardColumn.IN_PROGRESS, null, state.card("b")))

        awaitSaved(BoardColumn.TODO, listOf("a"), googleFilter)
        viewModel.awaitIdle()
        awaitSaved(BoardColumn.IN_PROGRESS, listOf("c", "b"), googleFilter)
        assertEquals(1L, taskDao.fetch(state.card("c").id)!!.order)
    }

    @Test
    fun googleDropAtTopOfColumnMovesDownBeforeNext() = runBlocking {
        createGoogleList()
        newGoogleTask("a")
        newGoogleTask("b")
        setStatus(newGoogleTask("c"), Task.Status.IN_PROCESS)
        val viewModel = viewModel(manualSort = true, filter = googleFilter)
        val state = viewModel.await { it.titles(BoardColumn.IN_PROGRESS) == listOf("c") }

        viewModel.onDrop(BoardDrop(state.card("a"), BoardColumn.IN_PROGRESS, null, state.card("c")))

        viewModel.awaitIdle()
        awaitSaved(BoardColumn.IN_PROGRESS, listOf("a", "c"), googleFilter)
        assertEquals(1L, taskDao.fetch(state.card("a").id)!!.order)
        assertEquals(0L, taskDao.fetch(state.card("b").id)!!.order)
    }

    @Test
    fun parentCarriesUncompletedSubtasksAndLeavesCompletedOnes() = runBlocking {
        val parent = newTask("parent")
        val open = newTask("open", parent = parent.id)
        val done = newTask("done", parent = parent.id, completed = true)
        val viewModel = viewModel()
        val state = viewModel.await { it.titles(BoardColumn.DONE) == listOf("done") }

        viewModel.onDrop(BoardDrop(state.card("parent"), BoardColumn.IN_PROGRESS, null, null))

        viewModel.awaitIdle()
        assertEquals(Task.Status.IN_PROCESS, taskDao.fetch(open.id)!!.status)
        assertTrue(taskDao.fetch(done.id)!!.isCompleted)
        assertEquals(Task.Status.NEEDS_ACTION, taskDao.fetch(done.id)!!.status)
    }

    @Test
    fun parentLeavingDoneTakesSubtasks() = runBlocking {
        val parent = newTask("parent", completed = true)
        val child = newTask("child", parent = parent.id, completed = true)
        val viewModel = viewModel()
        val state = viewModel.await { it.titles(BoardColumn.DONE) == listOf("parent") }
        val card = state.card("parent")

        viewModel.onDrop(BoardDrop(card, BoardColumn.IN_PROGRESS, null, null, card.subtasks))

        val moved = viewModel.state.value
        assertEquals(listOf("parent"), moved.titles(BoardColumn.IN_PROGRESS))
        assertEquals(listOf("child"), moved.card("parent").subtasks.map { it.task.title })
        assertEquals(emptyList<String>(), moved.titles(BoardColumn.DONE))
        viewModel.awaitIdle()
        assertFalse(taskDao.fetch(child.id)!!.isCompleted)
        assertEquals(Task.Status.IN_PROCESS, taskDao.fetch(child.id)!!.status)
        assertEquals(listOf("child"), viewModel.state.value.card("parent").subtasks.map { it.task.title })
        assertEquals(emptyList<String>(), viewModel.state.value.titles(BoardColumn.DONE))
    }

    @Test
    fun collapsedParentLeavingDoneTakesHiddenSubtasks() = runBlocking {
        val parent = newTask("parent", completed = true)
        val child = newTask("child", parent = parent.id, completed = true)
        val viewModel = viewModel()
        val state = viewModel.await { it.titles(BoardColumn.DONE) == listOf("parent") }
        viewModel.toggleSubtasks(state.card("parent"))
        val collapsed = viewModel.await { it.card("parent").subtasks.isEmpty() }

        viewModel.onDrop(BoardDrop(collapsed.card("parent"), BoardColumn.TODO, null, null))

        val moved = viewModel.state.value
        assertEquals(listOf("parent"), moved.titles(BoardColumn.TODO))
        assertEquals(1, moved.card("parent").subtaskCount)
        assertEquals(emptyList<String>(), moved.titles(BoardColumn.DONE))
        viewModel.awaitIdle()
        assertFalse(taskDao.fetch(child.id)!!.isCompleted)
        assertEquals(1, viewModel.state.value.card("parent").subtaskCount)
        assertEquals(emptyList<String>(), viewModel.state.value.titles(BoardColumn.DONE))
    }

    @Test
    fun movingParentRightAfterSubtaskLeavesSubtaskWhereItWasDropped() = runBlocking {
        val parent = newTask("parent")
        val child = newTask("child", parent = parent.id)
        val viewModel = viewModel()
        val state = viewModel.await { it.card("parent").subtasks.size == 1 }

        viewModel.onDrop(BoardDrop(state.card("parent").subtasks.single(), BoardColumn.DONE, null, null))
        viewModel.onDrop(BoardDrop(viewModel.state.value.card("parent"), BoardColumn.IN_PROGRESS, null, null))

        viewModel.awaitIdle()
        assertEquals(Task.Status.IN_PROCESS, taskDao.fetch(parent.id)!!.status)
        assertTrue(taskDao.fetch(child.id)!!.isCompleted)
    }

    @Test
    fun cancelledSubtaskStaysWithParent() = runBlocking {
        val parent = newTask("parent")
        val cancelled = newTask("cancelled", parent = parent.id)
        setStatus(cancelled, Task.Status.CANCELLED)
        val grandchild = newTask("grandchild", parent = cancelled.id)
        taskDao.setCollapsed(listOf(parent.id), true)
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }
        assertEquals(listOf("parent"), state.titles(BoardColumn.TODO))
        assertEquals(2, state.card("parent").subtaskCount)

        viewModel.onDrop(BoardDrop(state.card("parent"), BoardColumn.IN_PROGRESS, null, null))

        viewModel.awaitIdle()
        assertEquals(Task.Status.IN_PROCESS, taskDao.fetch(cancelled.id)!!.status)
        assertEquals(Task.Status.IN_PROCESS, taskDao.fetch(grandchild.id)!!.status)
    }

    @Test
    fun statusChangeMarksCaldavTaskDirty() = runBlocking {
        val task = newTask("a")
        suspend fun dirtyVersion() = db.dirtyDao().getDirtyStateByTaskIds(listOf(task.id))[task.id]?.dirtyVersion ?: 0
        val before = dirtyVersion()
        val viewModel = viewModel()
        val state = viewModel.await { it.columns.isNotEmpty() }

        viewModel.onDrop(BoardDrop(state.card("a"), BoardColumn.IN_PROGRESS, null, null))

        viewModel.awaitIdle()
        assertTrue(dirtyVersion() > before)
    }

    companion object {
        private const val GOOGLE_ACCOUNT = "google-account"
        private const val GOOGLE_LIST = "google-list"
        private const val DAY = 86_400_000L
        private const val HOUR = 3_600_000L
        private const val LIST_COLOR = -16738680
    }
}

private class RecordingReporting : Reporting {
    val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    val completed = CopyOnWriteArrayList<String>()
    override val tasksPreferences: TasksPreferences get() = throw UnsupportedOperationException()
    override val analyticsEnabled = true
    override fun logEvent(event: String, vararg params: Pair<String, Any>) {
        events.add(event to params.toMap())
    }
    override fun addTask(source: String) = Unit
    override fun completeTask(source: String) {
        completed.add(source)
    }
    override fun setSku(sku: String?) = Unit
    override fun reportException(t: Throwable, fatal: Boolean) = Unit
}
