package org.tasks.board

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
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
import org.junit.Assert.assertTrue
import androidx.lifecycle.ViewModelStore
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.tasks.MainDispatcherRule
import org.tasks.TaskListTest
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.data.TaskSaver
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_GOOGLE_TASKS
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Task
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.service.TaskCompleter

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
    ) = BoardViewModel(
        filter = filter,
        taskDao = taskDao,
        taskSaver = taskSaver,
        taskCompleter = completer,
        caldavDao = caldavDao,
        googleTaskDao = db.googleTaskDao(),
        queryPreferences = DefaultQueryPreferences().apply {
            isManualSort = manualSort
            showCompleted = false
        },
        refreshBroadcaster = refreshBroadcaster,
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
    }
}
