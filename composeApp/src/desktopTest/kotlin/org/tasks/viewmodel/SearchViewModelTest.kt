package org.tasks.viewmodel

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.tasks.InMemoryDataStore
import org.tasks.MainDispatcherRule
import org.tasks.TaskListTest
import org.tasks.compose.drawer.DrawerItem
import org.tasks.data.TaskContainer
import org.tasks.data.entity.Attachment
import org.tasks.data.entity.TagData
import org.tasks.data.entity.TaskAttachment
import org.tasks.data.entity.UserActivity
import org.tasks.data.entity.Task
import org.tasks.filters.TagFilter
import org.tasks.filters.CaldavFilter
import org.tasks.filters.MyTasksFilter
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.EmptyFilter
import org.tasks.filters.SearchFilter
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCompleter
import org.tasks.tasklist.HeaderFormatter
import org.tasks.tasklist.TasksResults
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class SearchViewModelTest : TaskListTest() {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private val taskCompleter = mock<TaskCompleter>()
    private val viewModels = ViewModelStore()
    private val created = mutableListOf<SearchViewModel>()

    @After
    fun clearViewModels() {
        viewModels.clear()
        runBlocking {
            withTimeout(10_000) {
                created.forEach { it.viewModelScope.coroutineContext.job.join() }
            }
        }
    }

    private fun viewModel(
        refreshFlow: Flow<Unit> = emptyFlow(),
        searchFilters: suspend (String) -> List<DrawerItem.Filter> = { emptyList() },
    ) = SearchViewModel(
        taskDao = taskDao,
        taskDeleter = mock(),
        deletionDao = mock(),
        taskSaver = mock(),
        taskCompleter = taskCompleter,
        tasksPreferences = TasksPreferences(InMemoryDataStore()),
        headerFormatter = HeaderFormatter(mock(), mock()),
        refreshFlow = refreshFlow,
        searchDao = db.searchDao(),
        searchFilters = searchFilters,
    ).also {
        created.add(it)
        viewModels.put("vm${viewModels.keys().size}", it)
    }

    private fun SearchViewModel.titles(): Set<String?>? =
        (results.value.tasks as? TasksResults.Results)?.tasks?.let { tasks ->
            (0 until tasks.size)
                .filterNot { tasks.isHeader(it) }
                .map { tasks.getItem(it).title }
                .toSet()
        }

    private suspend fun SearchViewModel.awaitFilter(
        predicate: (SearchFilter) -> Boolean = { true },
    ): SearchFilter = withTimeout(5_000) {
        results.mapNotNull { it.filter as? SearchFilter }.first(predicate)
    }

    private suspend fun SearchViewModel.assertResults(vararg expected: String) {
        try {
            withTimeout(5_000) { results.first { titles().orEmpty() == expected.toSet() } }
        } catch (e: TimeoutCancellationException) {
            assertEquals(expected.toSet(), titles().orEmpty())
        }
    }

    private suspend fun SearchViewModel.assertSettlesOn(vararg expected: String) {
        assertResults(*expected)
        delay(500)
        assertEquals(expected.toSet(), titles().orEmpty())
    }

    @Test
    fun leavingSearchDoesNotInterruptACompletion() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val saved = CompletableDeferred<Unit>()
        var completed = false
        taskCompleter.stub {
            onBlocking { setComplete(any<Task>(), any(), any()) } doSuspendableAnswer {
                started.complete(Unit)
                saved.await()
                completed = true
            }
        }
        val viewModel = viewModel()

        viewModel.onCompleteTask(TaskContainer(task = Task(id = 1)), true)
        withTimeout(10_000) { started.await() }
        viewModels.clear()
        saved.complete(Unit)
        withTimeout(10_000) { viewModel.viewModelScope.coroutineContext.job.join() }

        assertTrue(completed)
    }

    @Test
    fun blankQueryMatchesNothing() = runBlocking {
        newTask("milk")
        val viewModel = viewModel()

        viewModel.setQuery("   ")

        assertTrue(viewModel.state.value.filter is EmptyFilter)
        viewModel.assertSettlesOn()
    }

    @Test
    fun queryIsTrimmedForTheFilterButKeptForTheField() = runBlocking {
        val viewModel = viewModel()

        viewModel.setQuery(" milk ")

        assertEquals(" milk ", viewModel.query.value)
        assertEquals("milk", viewModel.awaitFilter().query)
    }

    @Test
    fun matchesTitlesAndNotes() = runBlocking {
        newTask("buy milk")
        newTask("eggs").also { taskDao.update(it.copy(notes = "oat milk")) }
        newTask("bread")
        val viewModel = viewModel()

        viewModel.setQuery("milk")

        viewModel.assertResults("buy milk", "eggs")
    }

    @Test
    fun clearingTheQueryClearsTheResults() = runBlocking {
        newTask("milk")
        val viewModel = viewModel()
        viewModel.setQuery("milk")
        viewModel.assertResults("milk")

        viewModel.setQuery("")

        viewModel.assertSettlesOn()
    }

    @Test
    fun skipsDeletedTasks() = runBlocking {
        newTask("milk").also { taskDao.update(it.copy(deletionDate = 1)) }
        newTask("more milk")
        val viewModel = viewModel()

        viewModel.setQuery("milk")

        viewModel.assertSettlesOn("more milk")
    }

    @Test
    fun publishesMatchingListsForTheTrimmedQuery() = runBlocking {
        val searched = mutableListOf<String>()
        val viewModel = viewModel { query ->
            searched.add(query)
            listOf(groceries)
        }

        viewModel.setQuery(" groc ")

        assertEquals(listOf(groceries), withTimeout(5_000) { viewModel.results.first { it.matchingFilters.isNotEmpty() }.matchingFilters })
        assertEquals(listOf("groc"), searched)

        viewModel.setQuery("")

        assertEquals(emptyList<DrawerItem.Filter>(), withTimeout(5_000) { viewModel.results.first { it.matchingFilters.isEmpty() }.matchingFilters })
    }

    private val list = CaldavFilter(
        calendar = CaldavCalendar(uuid = CALENDAR, account = ACCOUNT, name = "Groceries"),
        account = CaldavAccount(uuid = ACCOUNT),
    )

    @Test
    fun searchesEverythingUntilAskedToStayInTheScope() = runBlocking {
        val viewModel = viewModel()
        viewModel.setScope(list)
        viewModel.setQuery("milk")

        assertEquals(null, viewModel.awaitFilter().scope)

        viewModel.setSearchEverything(false)

        assertEquals(list, viewModel.awaitFilter { it.scope != null }.scope)
    }

    @Test
    fun myTasksIsNotAScope() = runBlocking {
        val viewModel = viewModel()

        viewModel.setScope(MyTasksFilter(title = "My Tasks"))

        assertEquals(null, viewModel.scope.value)
    }

    @Test
    fun scopedSearchShowsNoMatchingLists() = runBlocking {
        val viewModel = viewModel { listOf(groceries) }
        viewModel.setScope(list)
        viewModel.setSearchEverything(false)

        viewModel.setQuery("groc")
        delay(500)

        assertEquals(emptyList<DrawerItem.Filter>(), viewModel.results.value.matchingFilters)

        viewModel.setSearchEverything(true)

        assertEquals(listOf(groceries), withTimeout(5_000) { viewModel.results.first { it.matchingFilters.isNotEmpty() }.matchingFilters })
    }

    private suspend fun SearchViewModel.recordingResults(
        block: suspend (List<SearchResults>) -> Unit,
    ) = coroutineScope {
        val seen = CopyOnWriteArrayList<SearchResults>()
        val job = launch(Dispatchers.Unconfined) { results.collect { seen.add(it) } }
        block(seen)
        job.cancel()
    }

    private val groceries =
        DrawerItem.Filter(title = "Groceries", icon = null, filter = TagFilter(TagData(name = "Groceries")))

    @Test
    fun holdsTasksUntilSlowListMatchesArrive() = runBlocking {
        newTask("groc")
        val gate = CompletableDeferred<Unit>()
        val viewModel = viewModel {
            gate.await()
            listOf(groceries)
        }

        viewModel.recordingResults { seen ->
            viewModel.setQuery("groc")
            withTimeout(5_000) { viewModel.state.first { it.tasksFilter is SearchFilter } }
            delay(200)
            assertEquals(listOf(SearchResults()), seen)

            gate.complete(Unit)
            viewModel.assertSettlesOn("groc")

            assertEquals(2, seen.size)
            assertEquals(listOf(groceries), seen.last().matchingFilters)
        }
    }

    @Test
    fun refreshesMatchingListsWhenTasksChange() = runBlocking {
        val count = AtomicInteger()
        val viewModel = viewModel { listOf(groceries.copy(count = count.incrementAndGet())) }

        viewModel.setQuery("groc")
        withTimeout(5_000) { viewModel.results.first { it.matchingFilters.singleOrNull()?.count == 1 } }

        viewModel.invalidate()
        withTimeout(5_000) { viewModel.results.first { it.matchingFilters.singleOrNull()?.count == 2 } }
        Unit
    }

    @Test
    fun typingSearchesOnceItSettles() = runBlocking {
        newTask("groc")
        val searched = CopyOnWriteArrayList<String>()
        val viewModel = viewModel { query ->
            searched.add(query)
            listOf(groceries)
        }

        viewModel.recordingResults { seen ->
            listOf("g", "gr", "gro", "groc").forEach {
                viewModel.setQuery(it)
                delay(20)
            }
            viewModel.assertSettlesOn("groc")

            assertEquals(listOf("groc"), searched)
            assertEquals(2, seen.size)
        }
    }

    @Test
    fun keepsTheOldResultsUntilTheNewOnesAreReady() = runBlocking {
        newTask("milk")
        newTask("bread")
        val gate = CompletableDeferred<Unit>()
        val viewModel = viewModel { query ->
            if (query == "bread") gate.await()
            emptyList()
        }
        viewModel.setQuery("milk")
        viewModel.assertResults("milk")

        viewModel.setQuery("bread")
        withTimeout(5_000) { viewModel.state.first { (it.tasksFilter as? SearchFilter)?.query == "bread" } }
        assertEquals(setOf("milk"), viewModel.titles())

        gate.complete(Unit)
        viewModel.assertSettlesOn("bread")
    }

    @Test
    fun ranksByBestMatchWithoutGroups() = runBlocking {
        newTask("a long reminder about picking up milk", dueDate = 1_700_000_000_000)
        newTask("milk")
        val viewModel = viewModel()

        viewModel.setQuery("milk")
        viewModel.assertResults("milk", "a long reminder about picking up milk")

        val tasks = (viewModel.results.value.tasks as TasksResults.Results).tasks
        assertEquals(false, tasks.groupsEnabled)
        assertEquals(
            listOf("milk", "a long reminder about picking up milk"),
            (0 until tasks.size).map { tasks.getItem(it).title },
        )
    }

    @Test
    fun aLoneQuoteIsNotASearch() = runBlocking {
        newTask("milk")
        val viewModel = viewModel()

        viewModel.setQuery("\"")

        viewModel.assertSettlesOn()
        assertEquals(SearchResults(), viewModel.results.value)
    }

    private suspend fun comment(task: Task, message: String) =
        db.userActivityDao().insert(UserActivity(message = message, targetId = task.remoteId))

    private suspend fun attach(task: Task, filename: String) {
        val file = TaskAttachment(name = filename, uri = "file:///$filename")
        db.taskAttachmentDao().insert(file)
        val fileId = db.taskAttachmentDao().getAttachment(file.remoteId)!!.id!!
        db.taskAttachmentDao().insert(listOf(Attachment(task = task.id, fileId = fileId, attachmentUid = file.remoteId)))
    }

    @Test
    fun commentsAndAttachmentsArriveWithTheTasks() = runBlocking {
        newTask("milk")
        val errand = newTask("errand")
        comment(errand, "oat milk")
        attach(errand, "milk.png")
        val viewModel = viewModel()

        viewModel.recordingResults { seen ->
            viewModel.setQuery("milk")
            viewModel.assertSettlesOn("milk")

            assertEquals(2, seen.size)
            assertEquals(listOf("oat milk"), seen.last().comments.map { it.text })
            assertEquals(listOf("milk.png"), seen.last().attachments.map { it.text })
        }
    }

    @Test
    fun commentsFollowARefresh() = runBlocking {
        val errand = newTask("errand")
        comment(errand, "oat milk")
        val refreshes = MutableSharedFlow<Unit>()
        val viewModel = viewModel(refreshFlow = refreshes)
        viewModel.setQuery("milk")
        withTimeout(5_000) { viewModel.results.first { it.comments.size == 1 } }

        taskDao.update(errand.copy(deletionDate = 1))
        refreshes.emit(Unit)

        withTimeout(5_000) { viewModel.results.first { it.filter is SearchFilter && it.comments.isEmpty() } }
        Unit
    }
}
