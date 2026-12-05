package org.tasks.compose.drawer

import org.tasks.themes.TasksIcons
import org.tasks.compose.highlighted
import org.tasks.data.db.SearchTerms
import org.tasks.compose.components.SymbolIcon
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import org.tasks.filters.DrawerLayout
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.platform.testTag
import org.tasks.themes.TestTags
import org.tasks.compose.components.Chevron
import org.tasks.data.AccountIcon
import org.tasks.data.composeIcon
import org.tasks.data.composeTitle
import org.tasks.data.entity.CaldavAccount
import org.tasks.filters.FilterProvider
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.compose.components.SearchBar
import org.tasks.compose.components.TasksIcon
import org.tasks.kmp.formatNumber
import org.tasks.themes.contentColor
import org.tasks.themes.ThemeColorSpring
import org.tasks.themes.rememberThemeColor
import org.tasks.themes.isDarkTheme
import org.tasks.themes.ColorTone
import org.tasks.themes.tonalColor
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.cancel
import tasks.kmp.generated.resources.create_a_list
import tasks.kmp.generated.resources.delete
import tasks.kmp.generated.resources.list_group_delete_summary
import tasks.kmp.generated.resources.list_group_move_down
import tasks.kmp.generated.resources.list_group_move_up
import tasks.kmp.generated.resources.list_group_edit
import tasks.kmp.generated.resources.list_group_name
import tasks.kmp.generated.resources.new_filter
import tasks.kmp.generated.resources.new_list
import tasks.kmp.generated.resources.new_place
import tasks.kmp.generated.resources.new_tag
import tasks.kmp.generated.resources.not_signed_in
import tasks.kmp.generated.resources.save
import tasks.kmp.generated.resources.search
import tasks.kmp.generated.resources.sign_in

val DrawerItemInset = 8.dp

private val GroupIndent = 24.dp

val SearchButtonSize = 56.dp

private val SearchButtonGap = 16.dp

@Composable
fun TaskListDrawer(
    drawerOpen: Boolean,
    drawerState: org.tasks.viewmodel.DrawerViewModel.State,
    onQueryChange: (String) -> Unit,
    onClick: (DrawerItem) -> Unit,
    onAddClick: (DrawerItem.Header) -> Unit,
    onErrorClick: () -> Unit,
    onSignIn: () -> Unit = {},
    onRenameGroup: (DrawerItem.Group, String) -> Unit = { _, _ -> },
    onDeleteGroup: (DrawerItem.Group) -> Unit = {},
    onMoveGroup: (DrawerItem.Group, Int) -> Unit = { _, _ -> },
    /** A drag and drop of a list or group ended in a new [DrawerLayout] for the account. */
    onMoveLists: (String, DrawerLayout) -> Unit = { _, _ -> },
    expanded: Boolean = true,
    onExpandDrawer: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    searchButtonInset: Dp = 16.dp,
    showSearchButton: Boolean = true,
) {
    // The query lives in the view model, not here. Where the sidebar is pinned to a rail the modal
    // sheet's copy of this drawer is composed alongside the sidebar's, and a local copy let the two
    // disagree: closing the sheet cleared the shared query but only the sheet's own field, leaving
    // the sidebar showing a query the view model had already thrown away - over results that never
    // refreshed again, because a blank query is not searched for. Reading it from the one place it
    // is written means clearing it clears every copy at once.
    val query = if (showSearchButton) drawerState.menuQuery else ""
    var editGroup by remember { mutableStateOf<DrawerItem.Group?>(null) }

    // Open because this copy was asked to open it, or because there is a query to show. Both copies
    // filter by the same query, so a copy that mounts into a search already in progress has to show
    // the field it is filtering by rather than results with nothing to explain them.
    var searchRequested by remember { mutableStateOf(false) }
    val searchExpanded = searchRequested || query.isNotBlank()

    // Only on a close, never on mounting already closed: the sheet is composed while shut, and a
    // copy that cleared on mount wiped the search the sidebar was showing every time a task was
    // opened or closed in that width band.
    var wasOpen by remember { mutableStateOf(drawerOpen) }
    LaunchedEffect(drawerOpen) {
        if (wasOpen && !drawerOpen) {
            searchRequested = false
            onQueryChange("")
        }
        wasOpen = drawerOpen
    }

    val arrangement = if (query.isNotBlank()) Arrangement.Bottom else Arrangement.Top
    val displayedFilters = if (query.isNotBlank()) drawerState.searchItems else drawerState.drawerItems
    val systemBarPadding = WindowInsets.systemBars.asPaddingValues()
    val bottomNavPadding = systemBarPadding.calculateBottomPadding()
    val topGutter = systemBarPadding.calculateTopPadding() + searchButtonInset
    val bottomGutter = searchButtonInset + bottomNavPadding +
            if (showSearchButton) SearchButtonSize + SearchButtonGap else 0.dp

    // Drag and drop of lists and groups after a long press, only for accounts that have groups
    // (DrawerDrag); other rows keep the stock behaviour. Not in the rail or in search results.
    val dragEnabled = expanded && query.isBlank()
    val currentItems by rememberUpdatedState(displayedFilters)
    val currentOnMove by rememberUpdatedState(onMoveLists)
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var grabOffset by remember { mutableFloatStateOf(0f) }
    var drop by remember { mutableStateOf<DrawerDrag.Drop?>(null) }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    fun rowAt(y: Float): Pair<Int, Float>? {
        val info = listState.layoutInfo
        val contentY = y - info.beforeContentPadding
        val visible = info.visibleItemsInfo
        visible.firstOrNull { contentY >= it.offset && contentY < it.offset + it.size }?.let {
            return it.index to (contentY - it.offset) / it.size
        }
        val last = visible.lastOrNull() ?: return null
        return if (contentY >= last.offset + last.size && last.index == currentItems.lastIndex) {
            currentItems.size to 0f
        } else {
            null
        }
    }
    fun updateDrop() {
        val items = currentItems
        val dragged = items.indexOfFirst { it.key() == dragKey }
        drop = if (dragged < 0) {
            null
        } else {
            rowAt(dragY)?.let { (over, fraction) -> DrawerDrag.target(items, dragged, over, fraction) }
        }
    }
    val dragGesture = if (!dragEnabled) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val (index, _) = rowAt(press.position.y) ?: return@awaitEachGesture
            val items = currentItems
            if (!DrawerDrag.canDrag(items, index)) return@awaitEachGesture
            val row = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                ?: return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            dragKey = items[index].key()
            dragY = press.position.y
            grabOffset = press.position.y - (row.offset + listState.layoutInfo.beforeContentPadding)
            drop = null
            press.consume()
            var dropped = false
            try {
                while (true) {
                    // The Initial pass, so the row's click and the list's scrolling never see it.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == press.id } ?: break
                    change.consume()
                    if (!change.pressed) {
                        dropped = true
                        break
                    }
                    dragY = change.position.y
                    updateDrop()
                }
            } finally {
                val target = drop
                val now = currentItems
                val source = now.firstOrNull { it.key() == dragKey }
                val account = source?.let { DrawerDrag.groupedAccount(now, it) }
                if (dropped && target != null && account != null) {
                    val after = DrawerDrag.apply(now, account, target.move)
                    if (after != DrawerDrag.layout(now, account)) {
                        currentOnMove(account, after)
                    }
                }
                dragKey = null
                drop = null
            }
        }
    }
    // Scroll while the finger is near the top or the bottom of the list.
    LaunchedEffect(dragKey != null) {
        if (dragKey == null) return@LaunchedEffect
        val top = with(density) { (topGutter + 48.dp).toPx() }
        val bottomEdge = with(density) { (bottomGutter + 48.dp).toPx() }
        while (dragKey != null) {
            val height = listState.layoutInfo.viewportSize.height
            val delta = when {
                dragY < top -> -(top - dragY) / 6f
                dragY > height - bottomEdge -> (dragY - (height - bottomEdge)) / 6f
                else -> 0f
            }
            if (delta != 0f) {
                listState.scrollBy(delta)
                updateDrop()
            }
            delay(16)
        }
    }
    val draggedIndex = dragKey?.let { key -> displayedFilters.indexOfFirst { it.key() == key } } ?: -1
    val lifted = when {
        draggedIndex < 0 -> IntRange.EMPTY
        displayedFilters[draggedIndex] is DrawerItem.Group -> DrawerDrag.blockRange(displayedFilters, draggedIndex)
        else -> draggedIndex..draggedIndex
    }
    val lineColor = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .testTag(TestTags.NAVIGATION_DRAWER)
            .fillMaxSize()
            .consumeWindowInsets(PaddingValues(bottom = bottomNavPadding))
            .imePadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(dragGesture),
            state = listState,
            userScrollEnabled = dragKey == null,
            contentPadding = PaddingValues(
                top = topGutter,
                bottom = bottomGutter,
            ),
            verticalArrangement = arrangement,
        ) {
            itemsIndexed(items = displayedFilters, key = { _, it -> it.key() }) { index, item ->
                val isFirst = index == 0 ||
                        item is DrawerItem.Header ||
                        item is DrawerItem.SignIn
                val isLast = index == displayedFilters.lastIndex ||
                        displayedFilters[index + 1] is DrawerItem.Header ||
                        displayedFilters[index + 1] is DrawerItem.SignIn
                val cornerRadius = 16.dp
                val shape = when {
                    isFirst && isLast -> RoundedCornerShape(cornerRadius)
                    isFirst -> RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
                    isLast -> RoundedCornerShape(bottomStart = cornerRadius, bottomEnd = cornerRadius)
                    else -> RoundedCornerShape(0.dp)
                }
                val highlighted = drop?.highlightGroup?.let { highlight ->
                    (item is DrawerItem.Group && item.groupId == highlight) ||
                        DrawerDrag.groupAt(displayedFilters, index)?.groupId == highlight
                } ?: false
                val line = drop?.line?.takeIf { it.index == index }
                Surface(
                    modifier = Modifier
                        .padding(
                            start = DrawerItemInset,
                            end = DrawerItemInset,
                            top = if (isFirst && index > 0) 8.dp else 0.dp,
                        )
                        .alpha(if (index in lifted) 0.35f else 1f)
                        .then(
                            if (line == null) {
                                Modifier
                            } else {
                                Modifier.drawWithContent {
                                    drawContent()
                                    val stroke = 3.dp.toPx()
                                    val y = if (line.below) size.height - stroke / 2 else stroke / 2
                                    val dot = 5.dp.toPx()
                                    drawLine(lineColor, Offset(dot * 2, y), Offset(size.width, y), stroke)
                                    drawCircle(lineColor, dot, Offset(dot * 2, y))
                                }
                            }
                        ),
                    shape = shape,
                    color = if (highlighted) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    },
                ) {
                    when (item) {
                        is DrawerItem.Filter -> FilterItem(
                            item = item,
                            expanded = expanded,
                            onClick = { onClick(item) }
                        )
                        is DrawerItem.Header -> HeaderItem(
                            item = item,
                            expanded = expanded,
                            toggleCollapsed = { onClick(item) },
                            onAddClick = { onAddClick(item) },
                            onExpandDrawer = onExpandDrawer,
                            onErrorClick = onErrorClick,
                        )
                        is DrawerItem.SignIn -> SignInItem(
                            expanded = expanded,
                            onClick = onSignIn,
                            onExpandDrawer = onExpandDrawer,
                        )
                        is DrawerItem.Group -> GroupItem(
                            item = item,
                            expanded = expanded,
                            toggleCollapsed = { onClick(item) },
                            onEdit = { editGroup = item },
                        )
                    }
                }
            }
        }
        // The lifted row follows the finger.
        displayedFilters.getOrNull(draggedIndex)?.let { item ->
            Surface(
                modifier = Modifier
                    .offset { IntOffset(0, (dragY - grabOffset).roundToInt()) }
                    // Moved right, so the start of the insert line stays visible under it.
                    .padding(start = DrawerItemInset + 48.dp, end = DrawerItemInset)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 8.dp,
            ) {
                when (item) {
                    is DrawerItem.Filter -> FilterItem(item = item.copy(selected = false, indented = false), onClick = {})
                    is DrawerItem.Group -> GroupItem(item = item, toggleCollapsed = {}, onEdit = {})
                    else -> {}
                }
            }
        }
        AnimatedVisibility(
            visible = expanded && showSearchButton,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd),
        ) {
        SearchFab(
            accentColor = rememberThemeColor(drawerState.selectedFilter?.tint ?: 0).primaryColor,
            expanded = searchExpanded,
            onExpandedChange = { searchRequested = it },
            query = query,
            onQueryChange = onQueryChange,
            modifier = Modifier
                .padding(bottom = searchButtonInset + bottomNavPadding),
        )
        }
    }
    editGroup?.let { group ->
        EditGroupDialog(
            name = group.title,
            onDismiss = { editGroup = null },
            onRename = {
                onRenameGroup(group, it)
                editGroup = null
            },
            onDelete = {
                onDeleteGroup(group)
                editGroup = null
            },
            canMoveUp = group.canMoveUp,
            canMoveDown = group.canMoveDown,
            onMove = { offset ->
                onMoveGroup(group, offset)
                editGroup = null
            },
        )
    }
}

@Composable
private fun SearchFab(
    accentColor: Int,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }

    val containerColor by animateColorAsState(
        targetValue = if (expanded) MaterialTheme.colorScheme.surfaceContainerHigh
                      else Color(accentColor),
        animationSpec = ThemeColorSpring,
        label = "containerColor",
    )
    val contentColor by animateColorAsState(
        targetValue = if (expanded) MaterialTheme.colorScheme.onSurface
                      else Color(contentColor(accentColor)),
        animationSpec = ThemeColorSpring,
        label = "contentColor",
    )
    val elevation by animateDpAsState(
        targetValue = if (expanded) 0.dp else 6.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "elevation",
    )

    Surface(
        onClick = { if (!expanded) onExpandedChange(true) },
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = elevation,
        modifier = modifier.padding(horizontal = 16.dp),
    ) {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = {
                fadeIn(spring(stiffness = Spring.StiffnessMedium))
                    .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMedium)))
                    .using(SizeTransform(clip = true) { _, _ ->
                        spring(stiffness = Spring.StiffnessMedium)
                    })
            },
            contentAlignment = Alignment.CenterEnd,
        ) { isExpanded ->
            if (isExpanded) {
                SearchBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    text = query,
                    onTextChange = { onQueryChange(it) },
                    placeHolder = stringResource(Res.string.search),
                    onCloseClicked = {
                        if (query.isNotEmpty()) {
                            onQueryChange("")
                        } else {
                            onExpandedChange(false)
                        }
                    },
                    onSearchClicked = {},
                )
            } else {
                Box(
                    modifier = Modifier.size(SearchButtonSize),
                    contentAlignment = Alignment.Center,
                ) {
                    SymbolIcon(
                        name = TasksIcons.SEARCH,
                        contentDescription = stringResource(Res.string.search),
                    )
                }
            }
        }
    }

    LaunchedEffect(expanded) {
        if (expanded) {
            delay(100)
            focusRequester.requestFocus()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterItem(
    modifier: Modifier = Modifier,
    item: DrawerItem.Filter,
    expanded: Boolean = true,
    highlight: SearchTerms? = null,
    onClick: () -> Unit,
) {
    val tooltipState = rememberTooltipState()
    val scope = rememberCoroutineScope()
    var hoverJob by remember { mutableStateOf<Job?>(null) }
    TooltipBox(
        positionProvider = endTooltipPositionProvider(LocalLayoutDirection.current),
        tooltip = { if (!expanded) PlainTooltip { Text(item.title) } },
        state = tooltipState,
        enableUserInput = false,
    ) {
    MenuRow(
        padding = if (item.indented && expanded) {
            PaddingValues(start = 16.dp + GroupIndent, end = 16.dp)
        } else {
            PaddingValues(horizontal = 16.dp)
        },
        modifier = modifier
            .pointerInput(expanded) {
                if (expanded) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                hoverJob = scope.launch {
                                    delay(1000)
                                    tooltipState.show()
                                }
                            }
                            PointerEventType.Exit -> {
                                hoverJob?.cancel()
                                tooltipState.dismiss()
                            }
                        }
                    }
                }
            }
            .background(
                if (item.selected)
                    MaterialTheme.colorScheme.surfaceContainerHigh
                else
                    Color.Transparent
            )
            .clickable(onClick = onClick),
        onClick = onClick,
    ) {
        TasksIcon(
            label = item.icon,
            tint = when {
                item.color == 0 -> MaterialTheme.colorScheme.onSurface
                item.adjustColor && isDarkTheme() ->
                    Color(tonalColor(item.color, ColorTone.DARK_DRAWER))
                item.adjustColor ->
                    Color(tonalColor(item.color, ColorTone.LIGHT_DRAWER))
                else -> Color(item.color)
            }
        )
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = highlighted(item.title, highlight),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                )
                if (item.shareCount > 0) {
                    SymbolIcon(
                        name = when (item.shareCount) {
                            1 -> TasksIcons.PERM_IDENTITY
                            else -> TasksIcons.PEOPLE_OUTLINE
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Box(
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    if (item.count > 0) {
                        Text(
                            text = formatNumber(item.count),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
fun HeaderItem(
    modifier: Modifier = Modifier,
    item: DrawerItem.Header,
    expanded: Boolean = true,
    toggleCollapsed: () -> Unit,
    onAddClick: () -> Unit,
    onExpandDrawer: () -> Unit = {},
    onErrorClick: () -> Unit,
) {
    val collapsible = item.header.collapsible && item.hasChildren
    val isEmptyListAccount = !item.hasChildren &&
            item.canAdd &&
            item.header.subheaderType != NavigationDrawerSubheader.SubheaderType.PREFERENCE
    DrawerRow(
        modifier = modifier,
        icon = item.header.accountIcon,
        iconLabel = item.header.icon,
        title = item.title,
        subtitle = item.header.subtitle?.let { stringResource(it) },
        expanded = expanded,
        onClick = when {
            !item.hasChildren && item.canAdd -> if (expanded) onAddClick else onExpandDrawer
            collapsible -> toggleCollapsed
            else -> null
        },
    ) {
        if (collapsible) {
            IconButton(onClick = toggleCollapsed) {
                Chevron(item.collapsed)
            }
        }
        if (item.canAdd) {
            if (isEmptyListAccount) {
                TextButton(onClick = onAddClick) {
                    Text(
                        text = stringResource(Res.string.create_a_list),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            } else {
                IconButton(onClick = onAddClick) {
                    SymbolIcon(
                        name = TasksIcons.ADD,
                        contentDescription = stringResource(
                            when (item.header.addIntentRc) {
                                FilterProvider.REQUEST_NEW_TAGS -> Res.string.new_tag
                                FilterProvider.REQUEST_NEW_FILTER -> Res.string.new_filter
                                FilterProvider.REQUEST_NEW_PLACE -> Res.string.new_place
                                else -> Res.string.new_list
                            }
                        ),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (item.hasError) {
            IconButton(onClick = onErrorClick) {
                SymbolIcon(
                    name = TasksIcons.SYNC_PROBLEM,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
fun GroupItem(
    modifier: Modifier = Modifier,
    item: DrawerItem.Group,
    expanded: Boolean = true,
    toggleCollapsed: () -> Unit,
    onEdit: () -> Unit,
) {
    MenuRow(
        modifier = modifier,
        padding = PaddingValues(start = 16.dp),
        onClick = toggleCollapsed,
    ) {
        SymbolIcon(
            name = TasksIcons.FOLDER,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
        )
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = item.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                )
                if (item.collapsed && item.count > 0) {
                    Text(
                        text = formatNumber(item.count),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = onEdit) {
                    SymbolIcon(
                        name = TasksIcons.EDIT,
                        contentDescription = stringResource(Res.string.list_group_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = toggleCollapsed) {
                    Chevron(item.collapsed)
                }
            }
        }
    }
}

@Composable
private fun EditGroupDialog(
    name: String,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMove: (Int) -> Unit = {},
) {
    var text by remember { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.list_group_edit)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(Res.string.list_group_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
                        Text(stringResource(Res.string.list_group_move_up))
                    }
                    TextButton(onClick = { onMove(1) }, enabled = canMoveDown) {
                        Text(stringResource(Res.string.list_group_move_down))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(Res.string.list_group_delete_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onRename(text.trim()) },
                enabled = text.isNotBlank(),
            ) {
                Text(stringResource(Res.string.save))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text(
                        text = stringResource(Res.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        },
    )
}

@Composable
fun SignInItem(
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
    onClick: () -> Unit,
    onExpandDrawer: () -> Unit = {},
) {
    val account = remember { CaldavAccount(accountType = CaldavAccount.TYPE_TASKS) }
    DrawerRow(
        modifier = modifier,
        icon = account.composeIcon,
        iconLabel = null,
        title = account.composeTitle?.let { stringResource(it) } ?: "",
        subtitle = stringResource(Res.string.not_signed_in),
        expanded = expanded,
        onClick = if (expanded) onClick else onExpandDrawer,
    ) {
        TextButton(onClick = onClick) {
            Text(
                text = stringResource(Res.string.sign_in),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
private fun DrawerRow(
    modifier: Modifier = Modifier,
    icon: AccountIcon?,
    iconLabel: String?,
    title: String,
    subtitle: String?,
    expanded: Boolean,
    onClick: (() -> Unit)?,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    MenuRow(
        modifier = modifier,
        padding = PaddingValues(start = 16.dp),
        onClick = onClick,
    ) {
        if (icon != null) {
            Image(
                painter = painterResource(icon.drawable),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                colorFilter = if (icon.tinted) {
                    ColorFilter.tint(MaterialTheme.colorScheme.onSurface)
                } else {
                    null
                },
            )
        } else {
            TasksIcon(
                label = iconLabel,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium.copy(
                            lineHeight = MaterialTheme.typography.titleMedium.fontSize,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall.copy(
                                lineHeight = MaterialTheme.typography.labelSmall.fontSize,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                trailing()
            }
        }
    }
}


@Composable
fun MenuRow(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .height(48.dp)
            .padding(padding)
            .fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

private fun endTooltipPositionProvider(layoutDirection: LayoutDirection) =
    object : PopupPositionProvider {
        override fun calculatePosition(
            anchorBounds: IntRect,
            windowSize: IntSize,
            layoutDirection: LayoutDirection,
            popupContentSize: IntSize,
        ): IntOffset {
            val x = if (layoutDirection == LayoutDirection.Ltr)
                anchorBounds.right
            else
                anchorBounds.left - popupContentSize.width
            val y = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
            return IntOffset(x, y)
        }
    }
