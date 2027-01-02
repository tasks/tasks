package org.tasks.compose.search

import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.compose.drawer.DrawerItem
import org.tasks.data.Location
import org.tasks.data.TaskContainer
import org.tasks.data.TaskMatch
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Geofence
import org.tasks.data.entity.Place
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task
import org.tasks.filters.CaldavListCache
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.MyTasksFilter
import org.tasks.filters.PlaceFilter
import org.tasks.filters.SearchSection
import org.tasks.filters.TagFilter
import org.tasks.filters.TodayFilter
import org.tasks.tasklist.SectionedDataSource
import org.tasks.tasklist.TasksResults
import org.tasks.viewmodel.SearchResults
import org.tasks.viewmodel.searchFilter

@OptIn(ExperimentalTestApi::class)
class SearchScreenTest {
    private fun chips(
        accounts: List<CaldavAccount> = emptyList(),
        calendars: List<CaldavCalendar> = emptyList(),
        tags: List<TagData> = emptyList(),
    ) = ChipDataProvider(
        caldavLists = CaldavListCache(
            mock {
                on { watchAccounts() } doReturn flowOf(accounts)
                on { subscribeToCalendars() } doReturn flowOf(calendars)
            }
        ),
        tagDataDao = mock { on { subscribeToTags() } doReturn flowOf(tags) },
        refreshBroadcaster = mock(),
    )

    private val milk = TaskContainer(task = Task(id = 1, title = "Buy milk", remoteId = "uuid-1"))

    private fun results(vararg tasks: TaskContainer) =
        TasksResults.Results(SectionedDataSource(tasks = tasks.toList()))

    private lateinit var focusManager: FocusManager

    private class Calls {
        val queries = mutableListOf<String>()
        val opened = mutableListOf<Long>()
        val filters = mutableListOf<Filter>()
        val everything = mutableListOf<Boolean>()
        var backs = 0
        val created = mutableListOf<Pair<Filter?, String>>()
        var sorts = 0
    }

    private fun androidx.compose.ui.test.ComposeUiTest.show(
        query: String,
        tasks: TasksResults,
        calls: Calls = Calls(),
        matchingFilters: () -> List<DrawerItem.Filter> = { emptyList() },
        scope: Filter? = null,
        searchEverything: Boolean = true,
    ) = show({ query }, tasks, calls, matchingFilters, scope, searchEverything)

    private fun androidx.compose.ui.test.ComposeUiTest.show(
        query: () -> String,
        tasks: TasksResults,
        calls: Calls = Calls(),
        matchingFilters: () -> List<DrawerItem.Filter> = { emptyList() },
        scope: Filter? = null,
        searchEverything: Boolean = true,
        searched: () -> String = query,
        focusRequested: () -> Boolean = { false },
        onFocusHandled: () -> Unit = {},
        comments: List<TaskMatch> = emptyList(),
        attachments: List<TaskMatch> = emptyList(),
        chips: ChipDataProvider = chips(),
        currentTasks: () -> TasksResults = { tasks },
        height: () -> Dp? = { null },
    ) = setContent {
        focusManager = LocalFocusManager.current
        MaterialTheme {
            highlight = MaterialTheme.colorScheme.primaryContainer
            SearchScreen(
                query = query(),
                results = SearchResults(searchFilter(searched(), scope.takeUnless { searchEverything }), currentTasks(), matchingFilters(), comments, attachments),
                scope = scope,
                searchEverything = searchEverything,
                onSearchEverythingChange = { calls.everything.add(it) },
                chipDataProvider = chips,
                deletions = emptyMap(),
                onQueryChange = { calls.queries.add(it) },
                onBack = { calls.backs++ },
                onTaskClick = { calls.opened.add(it.id) },
                onCompleteTask = { _, _ -> },
                onToggleGroup = {},
                onToggleSubtasks = { _, _ -> },
                onFilterClick = { calls.filters.add(it) },
                onCreateTask = { filter, title -> calls.created.add(filter to title) },
                focusRequested = focusRequested(),
                onFocusHandled = onFocusHandled,
                onSortClick = { calls.sorts++ },
                modifier = height()?.let { Modifier.height(it) } ?: Modifier,
            )
        }
    }

    @Test
    fun resultsCanBeSorted() = runComposeUiTest {
        val calls = Calls()
        show(query = "milk", tasks = results(milk), calls = calls)

        onNodeWithTag(SEARCH_TOOLBAR_TAG).assertIsDisplayed()
        onNodeWithContentDescription("Sort").performClick()

        assertEquals(1, calls.sorts)
    }

    @Test
    fun aCollapsedScreenDoesNotBreakTheToolbar() = runComposeUiTest {
        var query by mutableStateOf("milk")
        var height by mutableStateOf<Dp>(600.dp)
        show(query = { query }, tasks = results(milk), height = { height })
        onNodeWithTag(SEARCH_TOOLBAR_TAG).assertIsDisplayed()

        height = 0.dp
        waitForIdle()
        query = "milk2"
        waitForIdle()

        height = 600.dp
        waitForIdle()
        onNodeWithTag(SEARCH_TOOLBAR_TAG).assertIsDisplayed()
    }

    @Test
    fun aToolbarThatWontFitBelowTheHeaderIsLeftOut() = runComposeUiTest {
        show(query = { "milk" }, tasks = results(milk), height = { 160.dp })

        assertEquals(0, onAllNodes(hasTestTag(SEARCH_TOOLBAR_TAG)).fetchSemanticsNodes().size)
    }

    @Test
    fun noResultsStillShowTheToolbar() = runComposeUiTest {
        show(query = "zzz", tasks = results())

        waitUntil { onAllNodes(hasText("No results")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag(SEARCH_TOOLBAR_TAG).assertIsDisplayed()
        onNodeWithContentDescription("Sort").assertIsDisplayed()
        assertEquals(0, count("Create new task"))
    }

    @Test
    fun aBlankQueryHasNoToolbar() = runComposeUiTest {
        show(query = "", tasks = results(milk))

        assertEquals(0, onAllNodes(hasTestTag(SEARCH_TOOLBAR_TAG)).fetchSemanticsNodes().size)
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
    fun aFocusRequestReturnsToTheFieldEachTime() = runComposeUiTest {
        var requested by mutableStateOf(false)
        show(
            query = { "milk" },
            tasks = results(milk),
            focusRequested = { requested },
            onFocusHandled = { requested = false },
        )
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsNotFocused()

        repeat(2) {
            runOnIdle { requested = true }
            waitUntil { !requested }
            onNodeWithTag(SEARCH_FIELD_TAG).assertIsFocused()
            runOnIdle { focusManager.clearFocus() }
            onNodeWithTag(SEARCH_FIELD_TAG).assertIsNotFocused()
        }
    }

    @Test
    fun aMatchOpensWhenClicked() = runComposeUiTest {
        val calls = Calls()
        show(query = "milk", tasks = results(milk), calls = calls)
        waitUntil { onAllNodes(hasText("Buy milk")).fetchSemanticsNodes().isNotEmpty() }

        onNodeWithText("Buy milk").performClick()

        assertEquals(listOf(1L), calls.opened)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.isHighlighted(text: String): Boolean {
        waitForIdle()
        val pixels = onNode(hasText(text) and !hasSetTextAction(), useUnmergedTree = true).captureToImage().toPixelMap()
        return (0 until pixels.width).any { x ->
            (0 until pixels.height).any { y -> pixels[x, y] == highlight }
        }
    }

    private var highlight = Color.Unspecified

    @Test
    fun matchesAreHighlighted() = runComposeUiTest {
        val notes = TaskContainer(task = Task(id = 2, title = "Groceries", notes = "- **mi**lk", remoteId = "uuid-2"))
        val comment = TaskMatch(id = 1, task = milk.task, text = "oat milk please")
        show(
            query = { "milk" },
            tasks = results(milk, notes),
            matchingFilters = { listOf(DrawerItem.Filter(title = "Milk run", icon = null, filter = TagFilter(TagData(name = "Milk run")))) },
            comments = listOf(comment),
        )
        waitUntil { onAllNodes(hasText("milk") and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }

        assertEquals(
            mapOf("Milk run" to true, "oat milk please" to true, "milk" to true, "Groceries" to false),
            listOf("Milk run", "oat milk please", "milk", "Groceries").associateWith { isHighlighted(it) },
        )
    }

    @Test
    fun highlightsFollowTheQuery() = runComposeUiTest {
        var query by mutableStateOf("bread")
        show(query = { query }, tasks = results(TaskContainer(task = Task(id = 1, title = "milk", remoteId = "uuid-1"))))
        waitUntil { onAllNodes(hasText("milk") and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(false, isHighlighted("milk"))

        query = "milk"
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsDisplayed()

        assertEquals(true, isHighlighted("milk"))
    }

    @Test
    fun typingReportsTheQuery() = runComposeUiTest {
        val calls = Calls()
        show(query = "", tasks = results(), calls = calls)

        onNodeWithTag(SEARCH_FIELD_TAG).performTextInput("milk")

        assertEquals(listOf("milk"), calls.queries)
    }

    private val groceries = TagFilter(TagData(name = "Groceries"))

    private val groceriesItem = DrawerItem.Filter(title = "Groceries", icon = null, filter = groceries)

    @Test
    fun matchingListsOpenWhenClicked() = runComposeUiTest {
        val calls = Calls()
        show(query = "groc", tasks = results(milk), calls = calls, matchingFilters = { listOf(groceriesItem) })
        waitUntil { onAllNodes(hasText("Groceries")).fetchSemanticsNodes().isNotEmpty() }

        onNodeWithText("Groceries").performClick()

        assertEquals(listOf<Filter>(groceries), calls.filters)
    }

    @Test
    fun aMatchingListIsAResultEvenWithoutTasks() = runComposeUiTest {
        show(query = "groc", tasks = results(), matchingFilters = { listOf(groceriesItem) })
        waitUntil { onAllNodes(hasText("Groceries")).fetchSemanticsNodes().isNotEmpty() }

        assertEquals(0, onAllNodes(hasText("No results")).fetchSemanticsNodes().size)
        assertEquals(1, onAllNodes(hasText("Tags")).fetchSemanticsNodes().size)
    }

    @Test
    fun newResultsStartAtTheTop() = runComposeUiTest {
        val searched = mutableStateOf("gro")
        val lists = mutableStateOf(emptyList<DrawerItem.Filter>())
        val many = (1L..50L).map {
            TaskContainer(task = Task(id = it, title = "Grocery $it", remoteId = "uuid-$it"))
        }
        show(
            query = { "groc" },
            tasks = results(*many.toTypedArray()),
            matchingFilters = { lists.value },
            searched = { searched.value },
        )
        waitUntil { count("Grocery 1") > 0 }
        onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        waitForIdle()
        assertEquals(0, count("Grocery 1"))

        Snapshot.withMutableSnapshot {
            searched.value = "groc"
            lists.value = listOf(groceriesItem)
        }

        waitForIdle()
        onNodeWithText("Tags").assertIsDisplayed()
        onNodeWithText("Groceries").assertIsDisplayed()
    }

    @Test
    fun noResultsMessageWaitsForTheSearch() = runComposeUiTest {
        show(query = "groc", tasks = TasksResults.Loading)

        waitForIdle()

        assertEquals(0, count("No results"))
    }

    private fun item(filter: Filter) = DrawerItem.Filter(title = filter.title!!, icon = null, filter = filter)

    private fun tags(count: Int) =
        (1..count).map { item(TagFilter(TagData(id = it.toLong(), remoteId = "tag-$it", name = "Tag $it"))) }

    private fun places(count: Int) =
        (1..count).map { item(PlaceFilter(Place(id = it.toLong(), uid = "place-$it", name = "Place $it"))) }

    private fun androidx.compose.ui.test.ComposeUiTest.count(text: String) =
        onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun androidx.compose.ui.test.ComposeUiTest.top(text: String) =
        onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun matchesAreGroupedByKindInDrawerOrder() = runComposeUiTest {
        val list = item(
            CaldavFilter(
                calendar = CaldavCalendar(uuid = "list", account = "account", name = "My list"),
                account = CaldavAccount(uuid = "account"),
            )
        )
        val filter = item(MyTasksFilter(title = "My filter"))
        show(query = "x", tasks = results(), matchingFilters = { listOf(list) + places(1) + tags(1) + filter })
        waitUntil { count("My list") > 0 }

        val rows = listOf("Filters", "My filter", "Tags", "Tag 1", "Places", "Place 1", "Lists", "My list")

        assertEquals(rows, rows.sortedBy { top(it) })
    }

    @Test
    fun kindsWithoutMatchesHaveNoHeader() = runComposeUiTest {
        show(query = "x", tasks = results(), matchingFilters = { tags(1) })
        waitUntil { count("Tag 1") > 0 }

        assertEquals(listOf(0, 1, 0, 0), listOf("Filters", "Tags", "Places", "Lists").map { count(it) })
    }

    @Test
    fun showMoreExpandsOnlyItsOwnSection() = runComposeUiTest {
        show(query = "x", tasks = results(), matchingFilters = { tags(5) + places(5) })
        waitUntil { count("Tag 1") > 0 }
        assertEquals(listOf(1, 0, 1, 0), listOf("Tag 3", "Tag 4", "Place 3", "Place 4").map { count(it) })

        onNodeWithTag(searchShowMoreTag(SearchSection.TAG)).performClick()
        waitForIdle()

        assertEquals(listOf(1, 1, 1, 0), listOf("Tag 4", "Tag 5", "Place 3", "Place 4").map { count(it) })
        onNodeWithTag(searchShowMoreTag(SearchSection.TAG)).assertDoesNotExist()
    }

    @Test
    fun showMoreNeverHidesASingleMatch() = runComposeUiTest {
        show(query = "x", tasks = results(), matchingFilters = { tags(4) + places(5) })
        waitUntil { count("Tag 1") > 0 }

        assertEquals(listOf(1, 1, 0, 0), listOf("Tag 4", "Place 3", "Place 4", "Place 5").map { count(it) })
        onNodeWithTag(searchShowMoreTag(SearchSection.TAG)).assertDoesNotExist()
        onNodeWithTag(searchShowMoreTag(SearchSection.PLACE)).assertExists()
    }

    @Test
    fun sectionsStayExpandedUntilNewResultsArrive() = runComposeUiTest {
        val query = mutableStateOf("x")
        val searched = mutableStateOf("x")
        show(
            query = { query.value },
            tasks = results(),
            matchingFilters = { tags(5) },
            searched = { searched.value },
        )
        waitUntil { count("Tag 1") > 0 }
        onNodeWithTag(searchShowMoreTag(SearchSection.TAG)).performClick()
        waitForIdle()

        query.value = "xy"
        waitForIdle()
        assertEquals(1, count("Tag 5"))

        searched.value = "xy"
        waitForIdle()
        assertEquals(0, count("Tag 5"))
    }

    @Test
    fun noScopeMeansNoToggle() = runComposeUiTest {
        show(query = "milk", tasks = results(milk))

        assertEquals(0, onAllNodes(hasTestTag(SEARCH_SCOPE_TAG)).fetchSemanticsNodes().size)
    }

    @Test
    fun theToggleSwitchesBetweenEverythingAndTheScope() = runComposeUiTest {
        val calls = Calls()
        show(query = "milk", tasks = results(milk), calls = calls, scope = groceries)

        onNodeWithText("This tag").performClick()
        onNodeWithText("Everywhere").performClick()

        assertEquals(listOf(false, true), calls.everything)
    }

    @Test
    fun theToggleNamesTheKindOfView() = listOf(
        CaldavFilter(
            calendar = CaldavCalendar(uuid = "list", account = "account", name = "My list"),
            account = CaldavAccount(uuid = "account"),
        ) to "This list",
        groceries to "This tag",
        PlaceFilter(Place(name = "Home")) to "This place",
        TodayFilter(title = "Today") to "This filter",
    ).forEach { (filter, label) ->
        runComposeUiTest {
            show(query = "", tasks = results(), scope = filter)

            onNodeWithText("Everywhere").assertIsDisplayed()
            onNodeWithText(label).assertIsDisplayed()
        }
    }

    @Test
    fun anEmptySearchOfOneViewNamesIt() = runComposeUiTest {
        show(query = "zzz", tasks = results(), scope = groceries, searchEverything = false)

        onNodeWithText("No results in Groceries").assertIsDisplayed()
        assertEquals(0, count("No results"))
    }

    @Test
    fun anEmptySearchOfEverythingDoesNotNameTheView() = runComposeUiTest {
        show(query = "zzz", tasks = results(), scope = groceries, searchEverything = true)

        onNodeWithText("No results").assertIsDisplayed()
    }

    @Test
    fun anEmptySearchOfOneViewCreatesATaskInIt() = runComposeUiTest {
        val calls = Calls()
        show(query = "zzz", tasks = results(), calls = calls, scope = groceries, searchEverything = false)

        onNodeWithContentDescription("New task").performClick()

        assertEquals(listOf<Pair<Filter?, String>>(groceries to "zzz"), calls.created)
    }

    @Test
    fun anEmptySearchOfEverythingCreatesATaskInNoView() = runComposeUiTest {
        val calls = Calls()
        show(query = "\"buy milk\" ", tasks = results(), calls = calls, scope = groceries, searchEverything = true)

        onNodeWithContentDescription("New task").performClick()

        assertEquals(listOf<Pair<Filter?, String>>(null to "buy milk"), calls.created)
    }

    private val readOnlyList = CaldavFilter(
        calendar = CaldavCalendar(
            uuid = "list",
            account = "account",
            name = "Shared",
            access = CaldavCalendar.ACCESS_READ_ONLY,
        ),
        account = CaldavAccount(uuid = "account"),
    )

    @Test
    fun aSearchOfAReadOnlyListCreatesATaskInNoView() = runComposeUiTest {
        val calls = Calls()
        show(query = "zzz", tasks = results(), calls = calls, scope = readOnlyList, searchEverything = false)

        onNodeWithText("No results in Shared").assertIsDisplayed()
        onNodeWithContentDescription("New task").performClick()

        assertEquals(listOf<Pair<Filter?, String>>(null to "zzz"), calls.created)
    }

    @Test
    fun aNewTaskGoesToTheScopeBeforeTheSearchFinishes() = runComposeUiTest {
        val calls = Calls()
        show(query = { "milk" }, searched = { "" }, tasks = results(), calls = calls, scope = groceries, searchEverything = false)

        onNodeWithContentDescription("New task").performClick()

        assertEquals(listOf<Pair<Filter?, String>>(groceries to "milk"), calls.created)
    }

    @Test
    fun aNewTaskGoesToNoListWhenSearchingEverything() = runComposeUiTest {
        val calls = Calls()
        show(query = { "milk" }, searched = { "" }, tasks = results(), calls = calls, scope = groceries, searchEverything = true)

        onNodeWithContentDescription("New task").performClick()

        assertEquals(listOf<Pair<Filter?, String>>(null to "milk"), calls.created)
    }

    @Test
    fun theNewTaskButtonUsesTheSearchText() = runComposeUiTest {
        val calls = Calls()
        show(query = "\"buy milk\" ", tasks = manyTasks, calls = calls, scope = groceries, searchEverything = false)
        waitUntil { count("Task 1") > 0 }

        onNodeWithContentDescription("New task").performClick()

        assertEquals(listOf<Pair<Filter?, String>>(groceries to "buy milk"), calls.created)
    }

    @Test
    fun matchesDoNotEndWithACreateTaskButton() = runComposeUiTest {
        show(query = "task", tasks = manyTasks, scope = groceries, searchEverything = false)
        waitUntil { count("Task 1") > 0 }

        onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Task 50"))

        assertEquals(0, count("Create new task"))
    }

    @Test
    fun aNewTaskIsOfferedWhenOnlyListsMatch() = runComposeUiTest {
        show(query = "gro", tasks = results(), matchingFilters = { listOf(groceriesItem) })

        onNodeWithContentDescription("New task").assertIsDisplayed()
    }

    @Test
    fun searchingOneViewHidesItsChip() {
        val account = CaldavAccount(uuid = "account")
        val calendars = listOf("Home list", "Work list").map { CaldavCalendar(uuid = it, account = "account", name = it) }
        val tags = listOf("Urgent", "Later").map { TagData(name = it, remoteId = it) }
        val place = Place(uid = "place", name = "Market")
        val chips = chips(listOf(account), calendars, tags)
        val task = TaskContainer(
            task = Task(id = 1, title = "Buy milk", remoteId = "uuid-1"),
            caldavTask = CaldavTask(task = 1, calendar = "Home list"),
            location = Location(Geofence(task = 1, place = "place"), place),
            tagsString = "Urgent,Later",
        )
        val all = listOf("Home list", "Market", "Urgent", "Later")

        listOf(
            CaldavFilter(calendar = calendars[0], account = account) to "Home list",
            PlaceFilter(place) to "Market",
            TagFilter(tags[0]) to "Urgent",
        ).forEach { (scope, hidden) ->
            listOf(true, false).forEach { everything ->
                runComposeUiTest {
                    show(query = { "milk" }, tasks = results(task), scope = scope, searchEverything = everything, chips = chips)
                    waitUntil(timeoutMillis = 5_000) { count("Later") > 0 && chips.listsCount == 2 }

                    assertEquals(
                        if (everything) all else all - hidden,
                        all.filter { count(it) > 0 },
                    )
                }
            }
        }
    }

    @Test
    fun theToggleIsCentered() = runComposeUiTest {
        show(query = "", tasks = results(), scope = groceries)

        val toggle = onNodeWithTag(SEARCH_SCOPE_TAG).fetchSemanticsNode().boundsInRoot
        val root = onRoot().fetchSemanticsNode().boundsInRoot

        assertEquals(root.center.x, toggle.center.x, 1f)
        assertTrue(toggle.width < root.width)
    }

    @Test
    fun tasksAreHeadedOnlyWhenListsMatchToo() = runComposeUiTest {
        val lists = mutableStateOf(tags(1))
        show(query = "x", tasks = results(milk), matchingFilters = { lists.value })
        waitUntil { count("Buy milk") > 0 }

        assertEquals(listOf("Tag 1", "Tasks", "Buy milk"), listOf("Tasks", "Buy milk", "Tag 1").sortedBy { top(it) })

        lists.value = emptyList()
        waitForIdle()
        assertEquals(0, count("Tasks"))
    }

    private fun matches(count: Int, text: String) = (1..count).map {
        TaskMatch(
            task = Task(id = 100L + it, title = "Task of $text $it", remoteId = "$text-$it"),
            id = it.toLong(),
            text = "$text $it",
        )
    }

    @Test
    fun commentsAndAttachmentsAreListedBetweenListsAndTasks() = runComposeUiTest {
        show(
            query = { "x" },
            tasks = results(milk),
            matchingFilters = { tags(1) },
            comments = matches(1, "Note"),
            attachments = matches(1, "File"),
        )
        waitUntil { count("Buy milk") > 0 }

        val rows = listOf(
            "Tag 1", "Comments", "Note 1", "Task of Note 1", "Attachments", "File 1", "Task of File 1", "Tasks", "Buy milk",
        )

        assertEquals(rows, rows.sortedBy { top(it) })
    }

    @Test
    fun commentsAndAttachmentsOpenTheirTask() = runComposeUiTest {
        val calls = Calls()
        show(
            query = { "x" },
            tasks = results(),
            calls = calls,
            comments = matches(2, "Note"),
            attachments = matches(1, "File"),
        )
        waitUntil { count("Note 2") > 0 }
        assertEquals(listOf(0, 0), listOf("No results", "Tasks").map { count(it) })

        onNodeWithText("Note 2").performClick()
        onNodeWithText("File 1").performClick()

        assertEquals(listOf(102L, 101L), calls.opened)
    }

    @Test
    fun longCommentSectionsShowMore() = runComposeUiTest {
        show(query = { "x" }, tasks = results(), comments = matches(5, "Note"))
        waitUntil { count("Note 1") > 0 }
        assertEquals(listOf(1, 0), listOf("Note 3", "Note 4").map { count(it) })

        onNodeWithTag(searchShowMoreTag(SearchSection.COMMENT)).performClick()
        waitForIdle()

        assertEquals(1, count("Note 5"))
    }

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
        show(query = "task", tasks = manyTasks, scope = groceries)
        waitUntil { count("Task 1") > 0 }
        assertTrue(top("Task 1") >= headerBottom())

        onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        waitForIdle()
        assertEquals(0f, headerBottom(), 1f)
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsNotDisplayed()
        onNodeWithTag(SEARCH_SCOPE_TAG).assertIsNotDisplayed()

        onNode(hasScrollToIndexAction()).performTouchInput { swipeDown(startY = centerY, endY = centerY + 250f) }
        waitForIdle()
        onNodeWithTag(SEARCH_FIELD_TAG).assertIsDisplayed()
        onNodeWithTag(SEARCH_SCOPE_TAG).assertIsDisplayed()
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
