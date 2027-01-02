package org.tasks.compose.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.CollapsingHeader
import org.tasks.compose.FloatingToolbar
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.compose.components.SearchBar
import org.tasks.compose.components.SymbolIcon
import org.tasks.compose.highlighted
import org.tasks.compose.drawer.FilterItem
import org.tasks.compose.drawer.MenuRow
import org.tasks.compose.platformNavigationBarsPadding
import org.tasks.compose.tasklist.TaskList
import org.tasks.data.TaskContainer
import org.tasks.data.TaskMatch
import org.tasks.data.db.SearchTerms
import org.tasks.filters.Filter
import org.tasks.filters.SearchFilter
import org.tasks.filters.SearchSection
import org.tasks.filters.searchSection
import org.tasks.tasklist.TasksResults
import org.tasks.themes.TasksIcons
import org.tasks.themes.rememberThemeColor
import org.tasks.viewmodel.SearchResults
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.back
import tasks.kmp.generated.resources.drawer_filters
import tasks.kmp.generated.resources.drawer_places
import tasks.kmp.generated.resources.drawer_tags
import tasks.kmp.generated.resources.lists
import tasks.kmp.generated.resources.tasks
import tasks.kmp.generated.resources.search
import tasks.kmp.generated.resources.search_attachments
import tasks.kmp.generated.resources.search_comments
import tasks.kmp.generated.resources.search_everywhere
import tasks.kmp.generated.resources.search_no_results
import tasks.kmp.generated.resources.search_no_results_in
import tasks.kmp.generated.resources.search_this_filter
import tasks.kmp.generated.resources.search_this_list
import tasks.kmp.generated.resources.search_this_place
import tasks.kmp.generated.resources.search_this_tag
import tasks.kmp.generated.resources.show_more

const val SEARCH_FIELD_TAG = "search-field"
const val SEARCH_HEADER_TAG = "search-header"
const val SEARCH_SCOPE_TAG = "search-scope"
const val SEARCH_TOOLBAR_TAG = "search-toolbar"
const val SEARCH_SECTION_LIMIT = 3

fun searchShowMoreTag(kind: SearchSection) = "search-show-more-$kind"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchScreen(
    query: String,
    results: SearchResults,
    scope: Filter?,
    searchEverything: Boolean,
    onSearchEverythingChange: (Boolean) -> Unit,
    chipDataProvider: ChipDataProvider,
    deletions: Map<String, Boolean>,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onTaskClick: (TaskContainer) -> Unit,
    onCompleteTask: (TaskContainer, Boolean) -> Unit,
    onToggleGroup: (Long) -> Unit,
    onToggleSubtasks: (Long, Boolean) -> Unit,
    onFilterClick: (Filter) -> Unit,
    onCreateTask: (Filter?, String) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    is24Hour: Boolean = false,
    focusRequested: Boolean = false,
    onFocusHandled: () -> Unit = {},
    onSortClick: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val (filter, tasksResults, matchingFilters, comments, attachments) = results
    val hasSections = matchingFilters.isNotEmpty() || comments.isNotEmpty() || attachments.isNotEmpty()
    val listState = rememberSaveable(filter, saver = LazyListState.Saver) { LazyListState() }
    val sections = remember(matchingFilters) { matchingFilters.groupBy { it.filter.searchSection } }
    var expandedSections by rememberSaveable(filter) { mutableStateOf(emptyList<SearchSection>()) }
    val tasks = (tasksResults as? TasksResults.Results)?.tasks
    val hasResults = query.isNotBlank() && tasks != null && (tasks.size > 0 || hasSections)
    val searched = (filter as? SearchFilter)?.scope
    val highlight = remember(filter) { (filter as? SearchFilter)?.terms }
    val createTask = {
        keyboard?.hide()
        onCreateTask(
            scope?.takeUnless { searchEverything || it.isReadOnly },
            SearchTerms.withoutQuotes(query),
        )
    }
    val header = remember { CollapsingHeader() }
    val toolbarScrollBehavior = FloatingToolbarDefaults.exitAlwaysScrollBehavior(
        exitDirection = FloatingToolbarExitDirection.Bottom,
    )
    LaunchedEffect(query, filter, hasResults, focusRequested) {
        header.expand()
        toolbarScrollBehavior.state.offset = 0f
        toolbarScrollBehavior.state.contentOffset = 0f
    }
    LaunchedEffect(listState.canScrollBackward) {
        if (!listState.canScrollBackward) {
            header.expand()
        }
    }
    Surface(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .nestedScroll(header)
            .nestedScroll(toolbarScrollBehavior),
        color = containerColor,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().imePadding()) {
            val headerHeight = with(LocalDensity.current) { header.height.toDp() }
            when {
                query.isBlank() || tasks == null -> Unit
                !hasResults -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = headerHeight + 32.dp, start = 16.dp, end = 16.dp),
                ) {
                    Text(
                        text = searched
                            ?.let { stringResource(Res.string.search_no_results_in, it.title.orEmpty()) }
                            ?: stringResource(Res.string.search_no_results),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> Box(
                    modifier = Modifier.drawWithContent {
                        clipRect(top = header.bottom) { this@drawWithContent.drawContent() }
                    },
                ) {
                    TaskList(
                        tasks = tasks,
                        filter = filter,
                        chipDataProvider = chipDataProvider,
                        deletions = deletions,
                        listState = listState,
                        topPadding = headerHeight,
                        onTaskClick = {
                            keyboard?.hide()
                            onTaskClick(it)
                        },
                        onCompleteTask = onCompleteTask,
                        onToggleGroup = onToggleGroup,
                        onToggleSubtasks = onToggleSubtasks,
                        onFilterClick = onFilterClick,
                        is24Hour = is24Hour,
                        header = {
                            if (hasSections) {
                                FILTER_SECTIONS.forEach { kind ->
                                    section(
                                        kind = kind,
                                        matches = sections[kind].orEmpty(),
                                        key = { it.key() },
                                        expanded = kind in expandedSections,
                                        onExpand = { expandedSections = expandedSections + kind },
                                    ) { item ->
                                        FilterItem(
                                            item = item,
                                            highlight = highlight,
                                            onClick = {
                                                keyboard?.hide()
                                                onFilterClick(item.filter)
                                            },
                                        )
                                    }
                                }
                                listOf(
                                    SearchSection.COMMENT to comments,
                                    SearchSection.ATTACHMENT to attachments,
                                ).forEach { (kind, matches) ->
                                    section(
                                        kind = kind,
                                        matches = matches,
                                        key = { it.id },
                                        expanded = kind in expandedSections,
                                        onExpand = { expandedSections = expandedSections + kind },
                                    ) { match ->
                                        TaskMatchRow(
                                            match = match,
                                            highlight = highlight,
                                            icon = if (kind == SearchSection.COMMENT) {
                                                TasksIcons.COMMENT
                                            } else {
                                                TasksIcons.ATTACHMENT
                                            },
                                            onClick = {
                                                keyboard?.hide()
                                                onTaskClick(TaskContainer(task = match.task))
                                            },
                                        )
                                    }
                                }
                                if (tasks.size > 0) {
                                    item(key = "tasks-header") {
                                        SectionTitle(stringResource(Res.string.tasks))
                                    }
                                }
                            }
                        },
                        footer = {
                            item(key = "navigation-bar") {
                                Spacer(Modifier.platformNavigationBarsPadding())
                            }
                        },
                    )
                }
            }
            val toolbarRoom = headerHeight + 80.dp + 32.dp
            if (query.isNotBlank() && maxHeight >= toolbarRoom) {
                val themeColor = rememberThemeColor(scope?.tint ?: 0)
                FloatingToolbar(
                    showMenuButton = false,
                    onMenuClick = {},
                    onSortClick = {
                        keyboard?.hide()
                        onSortClick()
                    },
                    onAddClick = createTask,
                    scrollBehavior = toolbarScrollBehavior,
                    fabContainerColor = Color(themeColor.primaryColor),
                    fabContentColor = Color(themeColor.onPrimaryColor),
                    filterTint = scope?.tint ?: 0,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .platformNavigationBarsPadding()
                        .padding(16.dp)
                        .testTag(SEARCH_TOOLBAR_TAG),
                )
            }
            Surface(
                color = Color.Transparent,
                modifier = Modifier
                    .onSizeChanged { header.resize(it.height) }
                    .graphicsLayer { translationY = header.offset }
                    .testTag(SEARCH_HEADER_TAG),
            ) {
                Column {
                    SearchBar(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .focusRequester(focusRequester)
                            .testTag(SEARCH_FIELD_TAG),
                        text = query,
                        onTextChange = onQueryChange,
                        placeHolder = stringResource(Res.string.search),
                        onCloseClicked = {
                            onQueryChange("")
                            focusRequester.requestFocus()
                        },
                        onSearchClicked = {
                            keyboard?.hide()
                            focusManager.clearFocus()
                        },
                        leadingIcon = {
                            IconButton(onClick = onBack) {
                                SymbolIcon(
                                    name = TasksIcons.ARROW_BACK,
                                    contentDescription = stringResource(Res.string.back),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                    )
                    if (scope != null) {
                        SearchScope(
                            scope = scope,
                            searchEverything = searchEverything,
                            onSearchEverythingChange = onSearchEverythingChange,
                        )
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (query.isEmpty()) {
            delay(100)
            focusRequester.requestFocus()
        }
    }
    LaunchedEffect(focusRequested) {
        if (focusRequested) {
            delay(100)
            focusRequester.requestFocus()
            onFocusHandled()
        }
    }
}

private val FILTER_SECTIONS = listOf(
    SearchSection.FILTER,
    SearchSection.TAG,
    SearchSection.PLACE,
    SearchSection.LIST,
)

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun TaskMatchRow(
    match: TaskMatch,
    highlight: SearchTerms?,
    icon: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SymbolIcon(
            name = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column {
            Text(
                text = highlighted(match.text, highlight),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = match.task.title.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun <T> LazyListScope.section(
    kind: SearchSection,
    matches: List<T>,
    key: (T) -> Any,
    expanded: Boolean,
    onExpand: () -> Unit,
    row: @Composable (T) -> Unit,
) {
    if (matches.isEmpty()) return
    val showAll = expanded || matches.size <= SEARCH_SECTION_LIMIT + 1
    item(key = "header-$kind") {
        SectionTitle(
            stringResource(
                when (kind) {
                    SearchSection.LIST -> Res.string.lists
                    SearchSection.TAG -> Res.string.drawer_tags
                    SearchSection.PLACE -> Res.string.drawer_places
                    SearchSection.FILTER -> Res.string.drawer_filters
                    SearchSection.COMMENT -> Res.string.search_comments
                    SearchSection.ATTACHMENT -> Res.string.search_attachments
                }
            )
        )
    }
    items(
        items = if (showAll) matches else matches.take(SEARCH_SECTION_LIMIT),
        key = { "$kind-${key(it)}" },
    ) { row(it) }
    if (!showAll) {
        item(key = "more-$kind") {
            MenuRow(
                modifier = Modifier.testTag(searchShowMoreTag(kind)),
                onClick = onExpand,
            ) {
                SymbolIcon(
                    name = TasksIcons.KEYBOARD_ARROW_DOWN,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = stringResource(Res.string.show_more),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchScope(
    scope: Filter,
    searchEverything: Boolean,
    onSearchEverythingChange: (Boolean) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .testTag(SEARCH_SCOPE_TAG),
        ) {
            val thisView = when (scope.searchSection) {
                SearchSection.LIST -> Res.string.search_this_list
                SearchSection.TAG -> Res.string.search_this_tag
                SearchSection.PLACE -> Res.string.search_this_place
                else -> Res.string.search_this_filter
            }
            listOf(true to stringResource(Res.string.search_everywhere), false to stringResource(thisView))
                .forEachIndexed { index, (everything, label) ->
                    SegmentedButton(
                        selected = searchEverything == everything,
                        onClick = { onSearchEverythingChange(everything) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                        icon = {},
                        label = {
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
        }
    }
}
