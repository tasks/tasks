package org.tasks.compose.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.CollapsingHeader
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.compose.components.SearchBar
import org.tasks.compose.components.SymbolIcon
import org.tasks.compose.tasklist.TaskList
import org.tasks.data.TaskContainer
import org.tasks.filters.Filter
import org.tasks.tasklist.TasksResults
import org.tasks.themes.TasksIcons
import org.tasks.viewmodel.SearchResults
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.back
import tasks.kmp.generated.resources.tasks
import tasks.kmp.generated.resources.search
import tasks.kmp.generated.resources.search_no_results

const val SEARCH_FIELD_TAG = "search-field"
const val SEARCH_HEADER_TAG = "search-header"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    query: String,
    results: SearchResults,
    chipDataProvider: ChipDataProvider,
    deletions: Map<String, Boolean>,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onTaskClick: (TaskContainer) -> Unit,
    onCompleteTask: (TaskContainer, Boolean) -> Unit,
    onToggleGroup: (Long) -> Unit,
    onToggleSubtasks: (Long, Boolean) -> Unit,
    onFilterClick: (Filter) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    is24Hour: Boolean = false,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val (filter, tasksResults) = results
    val listState = rememberSaveable(filter, saver = LazyListState.Saver) { LazyListState() }
    val tasks = (tasksResults as? TasksResults.Results)?.tasks
    val hasResults = query.isNotBlank() && tasks != null && tasks.size > 0
    val header = remember { CollapsingHeader() }
    LaunchedEffect(query, filter, hasResults) {
        header.expand()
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
            .nestedScroll(header),
        color = containerColor,
    ) {
        Box(modifier = Modifier.fillMaxSize().imePadding()) {
            val headerHeight = with(LocalDensity.current) { header.height.toDp() }
            when {
                query.isBlank() || tasks == null -> Unit
                !hasResults -> Text(
                    text = stringResource(Res.string.search_no_results),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = headerHeight + 32.dp),
                )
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
                    )
                }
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
}
