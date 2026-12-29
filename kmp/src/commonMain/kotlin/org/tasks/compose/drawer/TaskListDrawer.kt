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
import androidx.compose.material3.ExperimentalMaterial3Api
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
import tasks.kmp.generated.resources.create_a_list
import tasks.kmp.generated.resources.new_filter
import tasks.kmp.generated.resources.new_list
import tasks.kmp.generated.resources.new_place
import tasks.kmp.generated.resources.new_tag
import tasks.kmp.generated.resources.not_signed_in
import tasks.kmp.generated.resources.search
import tasks.kmp.generated.resources.sign_in
import tasks.kmp.generated.resources.settings
import tasks.kmp.generated.resources.back
import tasks.kmp.generated.resources.sidebar_collapse
import tasks.kmp.generated.resources.sidebar_expand
import org.tasks.compose.components.TooltipIconButton

val DrawerItemInset = 8.dp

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
    expanded: Boolean = true,
    onExpandDrawer: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    searchButtonInset: Dp = 16.dp,
    showSearchButton: Boolean = true,
    onSettingsClick: (() -> Unit)? = null,
    onMenuClick: () -> Unit = {},
    closeButton: Boolean = false,
    headerColor: Color = MaterialTheme.colorScheme.surface,
    endInset: Dp = DrawerItemInset,
) {
    // The query lives in the view model, not here. Where the sidebar is pinned to a rail the modal
    // sheet's copy of this drawer is composed alongside the sidebar's, and a local copy let the two
    // disagree: closing the sheet cleared the shared query but only the sheet's own field, leaving
    // the sidebar showing a query the view model had already thrown away - over results that never
    // refreshed again, because a blank query is not searched for. Reading it from the one place it
    // is written means clearing it clears every copy at once.
    val query = if (showSearchButton) drawerState.menuQuery else ""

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
    val statusBarPadding = systemBarPadding.calculateTopPadding()
    val topGutter = if (onSettingsClick != null) {
        statusBarPadding + DrawerHeaderHeight + 16.dp
    } else {
        statusBarPadding + searchButtonInset
    }
    val bottomGutter = searchButtonInset + bottomNavPadding +
            if (showSearchButton) SearchButtonSize + SearchButtonGap else 0.dp
    Box(
        modifier = Modifier
            .testTag(TestTags.NAVIGATION_DRAWER)
            .fillMaxSize()
            .consumeWindowInsets(PaddingValues(bottom = bottomNavPadding))
            .imePadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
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
                Surface(
                    modifier = Modifier
                        .padding(
                            start = DrawerItemInset,
                            end = endInset,
                            top = if (isFirst && index > 0) 8.dp else 0.dp,
                        ),
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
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
                    }
                }
            }
        }
        if (onSettingsClick != null) {
            DrawerHeader(
                expanded = expanded,
                onMenuClick = onMenuClick,
                closeButton = closeButton,
                onSettingsClick = onSettingsClick,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = statusBarPadding)
                    .fillMaxWidth()
                    .background(headerColor.copy(alpha = 0.8f))
                    .padding(
                        top = 8.dp,
                        bottom = 8.dp,
                        start = DrawerItemInset,
                        end = endInset,
                    ),
            )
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
}

@Composable
private fun DrawerHeader(
    expanded: Boolean,
    onMenuClick: () -> Unit,
    closeButton: Boolean,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val menu: @Composable () -> Unit = {
        val label = stringResource(
            when {
                closeButton -> Res.string.back
                expanded -> Res.string.sidebar_collapse
                else -> Res.string.sidebar_expand
            }
        )
        TooltipIconButton(
            tooltip = label,
            onClick = onMenuClick,
            modifier = if (closeButton) Modifier else Modifier.testTag(TestTags.SIDEBAR_TOGGLE),
        ) {
            SymbolIcon(
                name = if (closeButton) TasksIcons.ARROW_BACK else TasksIcons.MENU,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    val settings: @Composable () -> Unit = {
        val label = stringResource(Res.string.settings)
        TooltipIconButton(tooltip = label, onClick = onSettingsClick) {
            SymbolIcon(
                name = TasksIcons.SETTINGS,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    Box(
        modifier = modifier
            .height(DrawerHeaderHeight)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        menu()
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            settings()
        }
    }
}

private val DrawerHeaderHeight = 48.dp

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
    RailTooltip(title = item.title, expanded = expanded) { hover ->
    MenuRow(
        modifier = modifier
            .then(hover)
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
    RailTooltip(title = title, expanded = expanded) { hover ->
    MenuRow(
        modifier = modifier.then(hover),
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
}

/**
 * The name of a row on hover while the sidebar is a rail, where the row shows only its icon. The
 * hover modifier handed to [content] has to go on the row itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RailTooltip(
    title: String,
    expanded: Boolean,
    content: @Composable (hover: Modifier) -> Unit,
) {
    val tooltipState = rememberTooltipState()
    val scope = rememberCoroutineScope()
    var hoverJob by remember { mutableStateOf<Job?>(null) }
    // A tooltip still up when the rail expands would otherwise stay over the names.
    LaunchedEffect(expanded) {
        if (expanded) {
            hoverJob?.cancel()
            tooltipState.dismiss()
        }
    }
    TooltipBox(
        positionProvider = endTooltipPositionProvider(LocalLayoutDirection.current),
        tooltip = { if (!expanded && title.isNotBlank()) PlainTooltip { Text(title) } },
        state = tooltipState,
        enableUserInput = false,
    ) {
        content(
            Modifier.pointerInput(expanded) {
                if (expanded) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                hoverJob?.cancel()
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
        )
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
