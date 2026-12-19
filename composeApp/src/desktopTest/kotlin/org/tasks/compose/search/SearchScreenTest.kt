package org.tasks.compose.search

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.data.TaskContainer
import org.tasks.data.entity.Task
import org.tasks.filters.CaldavListCache
import org.tasks.tasklist.SectionedDataSource
import org.tasks.tasklist.TasksResults
import org.tasks.viewmodel.SearchResults
import org.tasks.viewmodel.searchFilter

@OptIn(ExperimentalTestApi::class)
class SearchScreenTest {
    private val chips = ChipDataProvider(
        caldavLists = CaldavListCache(
            mock {
                on { watchAccounts() } doReturn flowOf(emptyList())
                on { subscribeToCalendars() } doReturn flowOf(emptyList())
            }
        ),
        tagDataDao = mock { on { subscribeToTags() } doReturn flowOf(emptyList()) },
        refreshBroadcaster = mock(),
    )

    private val milk = TaskContainer(task = Task(id = 1, title = "Buy milk", remoteId = "uuid-1"))

    private fun results(vararg tasks: TaskContainer) =
        TasksResults.Results(SectionedDataSource(tasks = tasks.toList()))

    private class Calls {
        val queries = mutableListOf<String>()
        val opened = mutableListOf<Long>()
        var backs = 0
    }

    private fun androidx.compose.ui.test.ComposeUiTest.show(
        query: String,
        tasks: TasksResults,
        calls: Calls = Calls(),
    ) = show({ query }, tasks, calls)

    private fun androidx.compose.ui.test.ComposeUiTest.show(
        query: () -> String,
        tasks: TasksResults,
        calls: Calls = Calls(),
        searched: () -> String = query,
        currentTasks: () -> TasksResults = { tasks },
    ) = setContent {
        MaterialTheme {
            SearchScreen(
                query = query(),
                results = SearchResults(searchFilter(searched()), currentTasks()),
                chipDataProvider = chips,
                deletions = emptyMap(),
                onQueryChange = { calls.queries.add(it) },
                onBack = { calls.backs++ },
                onTaskClick = { calls.opened.add(it.id) },
                onCompleteTask = { _, _ -> },
                onToggleGroup = {},
                onToggleSubtasks = { _, _ -> },
                onFilterClick = {},
            )
        }
    }

    @Test
    fun aBlankQueryShowsNoResultsAndNoEmptyMessage() = runComposeUiTest {
        show(query = "", tasks = results(milk))

        assertEquals(0, onAllNodes(hasText("Buy milk")).fetchSemanticsNodes().size)
        assertEquals(0, onAllNodes(hasText("No results")).fetchSemanticsNodes().size)
    }

    @Test
    fun aQueryWithNoMatchesSaysSo() = runComposeUiTest {
        show(query = "zzz", tasks = results())

        waitUntil { onAllNodes(hasText("No results")).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun aMatchOpensWhenClicked() = runComposeUiTest {
        val calls = Calls()
        show(query = "milk", tasks = results(milk), calls = calls)
        waitUntil { onAllNodes(hasText("Buy milk")).fetchSemanticsNodes().isNotEmpty() }

        onNodeWithText("Buy milk").performClick()

        assertEquals(listOf(1L), calls.opened)
    }

    @Test
    fun typingReportsTheQuery() = runComposeUiTest {
        val calls = Calls()
        show(query = "", tasks = results(), calls = calls)

        onNodeWithTag(SEARCH_FIELD_TAG).performTextInput("milk")

        assertEquals(listOf("milk"), calls.queries)
    }

    @Test
    fun newResultsStartAtTheTop() = runComposeUiTest {
        val searched = mutableStateOf("gro")
        val many = (1L..50L).map {
            TaskContainer(task = Task(id = it, title = "Grocery $it", remoteId = "uuid-$it"))
        }
        show(
            query = { "groc" },
            tasks = results(*many.toTypedArray()),
            searched = { searched.value },
        )
        waitUntil { count("Grocery 1") > 0 }
        onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        waitForIdle()
        assertEquals(0, count("Grocery 1"))

        searched.value = "groc"

        waitForIdle()
        onNodeWithText("Grocery 1").assertIsDisplayed()
    }

    @Test
    fun noResultsMessageWaitsForTheSearch() = runComposeUiTest {
        show(query = "groc", tasks = TasksResults.Loading)

        waitForIdle()

        assertEquals(0, count("No results"))
    }

    private fun androidx.compose.ui.test.ComposeUiTest.count(text: String) =
        onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun androidx.compose.ui.test.ComposeUiTest.top(text: String) =
        onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun theSearchBarFillsTheWidthAndHoldsTheBackArrow() = runComposeUiTest {
        val calls = Calls()
        show(query = "", tasks = results(), calls = calls)

        val root = onRoot().fetchSemanticsNode().boundsInRoot
        val field = onNodeWithTag(SEARCH_FIELD_TAG).fetchSemanticsNode().boundsInRoot
        val back = onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        val margin = 16 * density.density
        assertEquals(margin, field.left, 1f)
        assertEquals(root.right - margin, field.right, 1f)
        assertTrue(back.left >= field.left && back.right <= field.right)

        onNodeWithContentDescription("Back").performClick()
        assertEquals(1, calls.backs)
    }

    private val manyTasks = results(
        *(1L..50L).map { TaskContainer(task = Task(id = it, title = "Task $it", remoteId = "uuid-$it")) }.toTypedArray()
    )

    private fun androidx.compose.ui.test.ComposeUiTest.headerBottom() =
        onNodeWithTag(SEARCH_HEADER_TAG).fetchSemanticsNode().let { it.positionInRoot.y + it.size.height }

    @Test
    fun theHeaderLeavesWhenScrollingDownAndReturnsWhenScrollingUp() = runComposeUiTest {
        show(query = "task", tasks = manyTasks)
        waitUntil { count("Task 1") > 0 }
        assertTrue(top("Task 1") >= headerBottom())

        onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        waitForIdle()
        assertEquals(0f, headerBottom(), 1f)
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsNotDisplayed()

        onNode(hasScrollToIndexAction()).performTouchInput { swipeDown(startY = centerY, endY = centerY + 250f) }
        waitForIdle()
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsDisplayed()
    }

    @Test
    fun theHeaderReturnsWhenTheResultsNoLongerScroll() = runComposeUiTest {
        var tasks by mutableStateOf(manyTasks)
        show(query = { "task" }, tasks = manyTasks, currentTasks = { tasks })
        waitUntil { onAllNodes(hasText("Task 1")).fetchSemanticsNodes().isNotEmpty() }
        onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        waitForIdle()
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsNotDisplayed()

        tasks = results(milk)
        waitUntil { onAllNodes(hasText("Buy milk")).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()

        onNodeWithTag(SEARCH_FIELD_TAG).assertIsDisplayed()
    }

    @Test
    fun theHeaderReturnsWhenTheSearchChanges() = runComposeUiTest {
        val query = mutableStateOf("task")
        show(query = { query.value }, tasks = manyTasks, searched = { "task" })
        waitUntil { count("Task 1") > 0 }
        onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        waitForIdle()
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsNotDisplayed()

        query.value = "tas"
        waitForIdle()

        onNodeWithTag(SEARCH_FIELD_TAG).assertIsDisplayed()
    }

    @Test
    fun pressingEnterLeavesTheField() = runComposeUiTest {
        show(query = "milk", tasks = results(milk))
        onNodeWithTag(SEARCH_FIELD_TAG).performClick()
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsFocused()

        onNodeWithTag(SEARCH_FIELD_TAG).performImeAction()

        onNodeWithTag(SEARCH_FIELD_TAG).assertIsNotFocused()
    }
}
