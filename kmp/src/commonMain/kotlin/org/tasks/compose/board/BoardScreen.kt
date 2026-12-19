package org.tasks.compose.board

import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import org.tasks.compose.FloatingToolbar
import androidx.compose.material3.FloatingToolbarDefaults
import org.tasks.themes.rememberThemeColor
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.semantics.onClick
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import org.tasks.kmp.formatNumber
import org.tasks.kmp.org.tasks.themes.ColorProvider
import androidx.compose.foundation.border
import org.tasks.themes.contentColor
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import tasks.kmp.generated.resources.lists
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Surface
import org.tasks.xr.SpatialControls
import org.tasks.xr.SpatialSidePanel
import org.tasks.xr.PanelSide
import androidx.compose.runtime.CompositionLocalProvider
import tasks.kmp.generated.resources.close
import tasks.kmp.generated.resources.new_task
import tasks.kmp.generated.resources.settings
import tasks.kmp.generated.resources.sort_mode
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.layout.layout
import tasks.kmp.generated.resources.collapse_group
import tasks.kmp.generated.resources.expand_group
import tasks.kmp.generated.resources.hidden_task_count
import tasks.kmp.generated.resources.task_count
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import org.jetbrains.compose.resources.stringResource
import org.tasks.board.BoardCard
import org.tasks.board.MAX_PILE_LAYERS
import org.tasks.board.BoardColumn
import org.tasks.board.BoardDrop
import org.tasks.board.BoardViewModel
import org.tasks.board.SubtaskSlot
import org.tasks.board.carriedBy
import org.tasks.board.siblingsAround
import org.tasks.compose.TasksDialog
import org.tasks.compose.components.SymbolIcon
import org.tasks.data.TaskContainer
import org.tasks.data.entity.Task
import org.tasks.themes.ColorTone
import org.tasks.themes.tonalColor
import org.tasks.themes.TasksIcons
import org.tasks.xr.LocalSpatialControls
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.board_column_in_progress
import tasks.kmp.generated.resources.board_column_todo
import tasks.kmp.generated.resources.board_full_space
import tasks.kmp.generated.resources.board_home_space
import tasks.kmp.generated.resources.collapse_subtasks
import tasks.kmp.generated.resources.expand_subtasks
import tasks.kmp.generated.resources.done
import tasks.kmp.generated.resources.no_title
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

@Composable
fun BoardScreen(
    state: BoardViewModel.State,
    onDrop: (BoardDrop) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onCardClick: ((BoardCard) -> Unit)? = null,
    onToggleSubtasks: ((BoardCard) -> Unit)? = null,
    onToggleGroup: (BoardColumn, Long) -> Unit = { _, _ -> },
    startPanel: (@Composable (closePanel: () -> Unit) -> Unit)? = null,
    editor: (@Composable () -> Unit)? = null,
    onDismissEditor: () -> Unit,
    settings: BoardSettings? = BoardSettings(),
    onSettingsChange: ((update: (BoardSettings) -> BoardSettings) -> Unit)? = null,
    onNewTask: (() -> Unit)? = null,
    onSort: (() -> Unit)? = null,
    onFullSpaceRequested: (Boolean) -> Unit = {},
) {
    val spatial = LocalSpatialControls.current
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val openSettings: (() -> Unit)? = onSettingsChange?.takeIf { settings != null }?.let { { showSettings = true } }
    val actions: @Composable () -> Unit = {
        BoardActions(spatial = spatial, onSettings = openSettings, onClose = onBack, onFullSpaceRequested = onFullSpaceRequested)
    }
    val fullSpace = spatial?.isFullSpace == true
    DisposableEffect(spatial) {
        val registration = spatial?.holdFullSpace()
        onDispose { registration?.release() }
    }
    val windowSize = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }
    val dialogHeight = min(windowSize.height * 0.9f, 880.dp)
    fun dialogWidth(preferred: Dp) = min(preferred, windowSize.width - 32.dp).coerceAtLeast(0.dp)
    var showPicker by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(fullSpace, startPanel == null) {
        if (fullSpace || startPanel == null) showPicker = false
    }
    var showDockedPanel by rememberSaveable { mutableStateOf(true) }
    if (fullSpace && startPanel != null && showDockedPanel) {
        DockedPanel(spatial = spatial, side = PanelSide.START, width = 360.dp) { startPanel {} }
    }
    if (showPicker && startPanel != null && !fullSpace) {
        BoardDialog(onDismiss = { showPicker = false }) {
            DialogSurface(width = dialogWidth(400.dp), height = dialogHeight) { startPanel { showPicker = false } }
        }
    }
    if (showSettings && onSettingsChange != null && settings != null) {
        BoardDialog(onDismiss = { showSettings = false }) {
            BoardSettingsContent(
                settings = settings,
                onChange = onSettingsChange,
                onDone = { showSettings = false },
                width = dialogWidth(480.dp),
                maxHeight = dialogHeight,
            )
        }
    }
    val dockEditor = fullSpace && remember(editor != null) { fullSpace }
    var dockedEditorComposed by remember { mutableStateOf(false) }
    var dialogEditorComposed by remember { mutableStateOf(false) }
    if (editor != null && dockEditor && !dialogEditorComposed) {
        DockedPanel(spatial = spatial, side = PanelSide.END, width = 480.dp) {
            TrackComposed { dockedEditorComposed = it }
            editor()
        }
    } else if (editor != null && !dockEditor && !dockedEditorComposed) {
        BoardDialog(onDismiss = onDismissEditor) {
            DialogSurface(width = dialogWidth(600.dp), height = dialogHeight) {
                TrackComposed { dialogEditorComposed = it }
                editor()
            }
        }
    }
    Row(
        modifier = modifier
            .fillMaxSize()
            .background(boardPalette().board)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        if (fullSpace) {
            DockedPanel(spatial = spatial, side = PanelSide.BOTTOM, width = 560.dp, background = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ControlBar(
                        title = state.title,
                        spatial = spatial,
                        onMenu = if (startPanel != null) {
                            { showDockedPanel = !showDockedPanel }
                        } else {
                            null
                        },
                        onNewTask = onNewTask,
                        onSort = onSort,
                        onSettings = openSettings,
                        onClose = onBack,
                        onFullSpaceRequested = onFullSpaceRequested,
                    )
                }
            }
        }
        CompositionLocalProvider(LocalBoardSettings provides (settings ?: BoardSettings())) {
        key(state.key) {
        Whiteboard(
            state = state,
            settingsLoaded = settings != null,
            onDrop = onDrop,
            onCardClick = onCardClick,
            onToggleSubtasks = onToggleSubtasks,
            onToggleGroup = onToggleGroup,
            title = if (fullSpace) null else state.title,
            titleTint = state.tint,
            onMenuClick = if (startPanel != null) {
                { showPicker = true }
            } else {
                null
            },
            actions = if (fullSpace) null else actions,
            onNewTask = if (fullSpace) null else onNewTask,
            onSort = if (fullSpace) null else onSort,
            onBoardTap = if (dockEditor && editor != null) onDismissEditor else null,
            openWhileDragging = fullSpace,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        }
        }
    }
}

private val LocalBoardSettings = staticCompositionLocalOf { BoardSettings() }

@Composable
private fun BoardDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    TasksDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        content = content,
    )
}

@Composable
private fun TrackComposed(onChange: (Boolean) -> Unit) {
    val current by rememberUpdatedState(onChange)
    DisposableEffect(Unit) {
        current(true)
        onDispose { current(false) }
    }
}

@Composable
private fun DockedPanel(
    spatial: SpatialControls,
    side: PanelSide,
    width: Dp,
    background: Boolean = true,
    content: @Composable () -> Unit,
) {
    SpatialSidePanel(spatial = spatial, side = side, width = width) {
        if (background) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxSize(),
            ) {
                content()
            }
        } else {
            content()
        }
    }
}

@Composable
private fun DialogSurface(width: Dp, height: Dp, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.size(width, height),
    ) {
        content()
    }
}

@Composable
private fun ControlBar(
    title: String,
    spatial: SpatialControls,
    onMenu: (() -> Unit)?,
    onNewTask: (() -> Unit)?,
    onSort: (() -> Unit)?,
    onSettings: (() -> Unit)?,
    onClose: () -> Unit,
    onFullSpaceRequested: (Boolean) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            if (onMenu != null) {
                IconButton(onClick = onMenu) {
                    SymbolIcon(TasksIcons.MENU, contentDescription = stringResource(Res.string.lists))
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(max = 320.dp)
                    .padding(horizontal = 8.dp),
            )
            if (onNewTask != null) {
                IconButton(onClick = onNewTask) {
                    SymbolIcon(TasksIcons.ADD, contentDescription = stringResource(Res.string.new_task))
                }
            }
            if (onSort != null) {
                IconButton(onClick = onSort) {
                    SymbolIcon(TasksIcons.SWAP_VERT, contentDescription = stringResource(Res.string.sort_mode))
                }
            }
            IconButton(onClick = {
                onFullSpaceRequested(false)
                spatial.requestHomeSpace()
            }) {
                SymbolIcon(TasksIcons.CLOSE_FULLSCREEN, contentDescription = stringResource(Res.string.board_home_space))
            }
            if (onSettings != null) {
                IconButton(onClick = onSettings) {
                    SymbolIcon(TasksIcons.SETTINGS, contentDescription = stringResource(Res.string.settings))
                }
            }
            IconButton(onClick = onClose) {
                SymbolIcon(TasksIcons.CLEAR, contentDescription = stringResource(Res.string.close))
            }
        }
    }
}

@Composable
private fun BoardActions(
    spatial: SpatialControls?,
    onSettings: (() -> Unit)?,
    onClose: () -> Unit,
    onFullSpaceRequested: (Boolean) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (spatial != null) {
            OrbiterButton(
                icon = TasksIcons.OPEN_IN_FULL,
                contentDescription = stringResource(Res.string.board_full_space),
                onClick = {
                    onFullSpaceRequested(true)
                    spatial.requestFullSpace()
                },
            )
        }
        if (onSettings != null) {
            OrbiterButton(
                icon = TasksIcons.SETTINGS,
                contentDescription = stringResource(Res.string.settings),
                onClick = onSettings,
            )
        }
        OrbiterButton(
            icon = TasksIcons.CLEAR,
            contentDescription = stringResource(Res.string.close),
            onClick = onClose,
        )
    }
}

@Composable
private fun OrbiterButton(icon: String, contentDescription: String, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        shape = CircleShape,
        modifier = Modifier.size(52.dp),
    ) {
        SymbolIcon(icon, contentDescription = contentDescription)
    }
}

private data class Move(
    val column: BoardColumn,
    val next: Long?,
    val subtask: SubtaskSlot? = null,
)

private fun Move.index(cards: List<BoardCard>) =
    cards.indexOfFirst { it.id == next }.takeIf { next != null && it >= 0 } ?: cards.size

private data class Drag(
    val card: BoardCard,
    val carried: List<BoardCard>,
    val from: BoardColumn,
    val grab: Offset,
    val pointerId: PointerId,
)

private suspend fun AwaitPointerEventScope.awaitReleaseOnFinalPass(id: PointerId): PointerInputChange? {
    while (true) {
        val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == id } ?: return null
        if (change.isConsumed) return null
        if (!change.pressed) return change
    }
}

private data class Hover(
    val stack: Long,
    val note: Long,
    val label: Boolean,
)

private data class StackHit(
    val card: BoardCard,
    val origin: Offset,
    val carried: List<BoardCard>,
    val label: Boolean,
)

private class BoardGeometry(
    val width: Float,
    val height: Float,
    val bottomInset: Float,
    hasTitle: Boolean,
    textScale: Float,
    noteScale: Float,
    density: Density,
) : Density by density {
    val padding = 24.dp.toPx()
    val spacing = 14.dp.toPx() * noteScale
    val stickyHeight = STICKY_HEIGHT.toPx() * noteScale
    private val minStickyWidth = 200.dp.toPx() * noteScale
    private val maxStickyWidth = 280.dp.toPx() * noteScale
    val subtaskStep = 26.dp.toPx() + STICKY_LINE_HEIGHT.toPx() * textScale
    val subtaskIndent = 16.dp.toPx() * noteScale
    val columnWidth = (width - 2 * padding) / COLUMNS.size
    val headerTop = padding + if (hasTitle) 16.dp.toPx() + 48.sp.toPx() * textScale else 0f
    val areaTop = headerTop + 54.dp.toPx() + 34.sp.toPx() * textScale
    private val margin = 22.dp.toPx()
    val underline = areaTop - margin
    val markerWidth = 5.dp.toPx()
    private val markerInset = 8.dp.toPx()
    val underlineStroke = markerPoints(
        start = Offset(padding - markerInset, underline),
        end = Offset(width - padding + markerInset, underline + 3.dp.toPx()),
        seed = UNDERLINE_SEED,
    )
    private val underlineEdge = underlineStroke.map { it + Offset(0f, markerWidth / 2) }
    val clipTop = floor(underlineEdge.minOf { it.y } - 1.dp.toPx())
    private val columnInset = min(margin, columnWidth / 10)
    val lanes = max(1, floor((columnWidth - 2 * columnInset + spacing) / (minStickyWidth + spacing)).toInt())
    val stickyWidth = min((columnWidth - 2 * columnInset - (lanes - 1) * spacing) / lanes, maxStickyWidth)
        .coerceAtLeast(min(96.dp.toPx(), columnWidth))
    val laneStart = ((columnWidth - lanes * stickyWidth - (lanes - 1) * spacing) / 2).coerceAtLeast(0f)
    val labelWidth = (STICKY_PADDING_X + TOGGLE_RESERVED).toPx()
    val labelHeight = 44.dp.toPx()
    private val maxIndent = min(subtaskIndent * MAX_INDENT_LEVELS, stickyWidth / 4)
    private val pileStep = Offset(PILE_STEP_X.toPx(), PILE_STEP_Y.toPx())

    fun columnX(index: Int) = padding + index * columnWidth

    val columnClips = COLUMNS.indices.map { index ->
        GenericShape { size, layoutDirection ->
            val left = columnX(index)
            val edge = underlineEdge.map {
                val x = if (layoutDirection == LayoutDirection.Rtl) left + columnWidth - it.x else it.x - left
                Offset(x, it.y - clipTop)
            }
            smoothTo(edge)
            lineTo(edge.last().x, size.height)
            lineTo(edge.first().x, size.height)
            close()
        }
    }

    fun column(x: Float) =
        COLUMNS[floor((x - padding) / columnWidth).toInt().coerceIn(0, COLUMNS.lastIndex)]

    fun lane(localX: Float) =
        floor((localX - laneStart + spacing / 2) / (stickyWidth + spacing)).toInt().coerceIn(0, lanes - 1)

    fun height(card: BoardCard) = stickyHeight + card.subtasks.size * subtaskStep

    fun indent(card: BoardCard) = min(subtaskIndent * card.level, maxIndent)

    fun shape(card: BoardCard) = StackShape(
        card = card,
        areas = (listOf(card) + card.subtasks).mapIndexed { i, note ->
            val left = if (i == 0) 0f else indent(note)
            val top = i * subtaskStep
            val rect = Rect(left, top, stickyWidth, top + stickyHeight)
            NoteArea(note, rect, (0..note.pileLayers()).map { rect.translate(pileStep * it.toFloat()) })
        },
        labelSize = Size(labelWidth, labelHeight),
    )
}

private class StackShape(
    private val card: BoardCard,
    private val areas: List<NoteArea>,
    private val labelSize: Size,
) {
    val reach = areas.flatMap { it.sheets }.let { sheets ->
        Offset(sheets.maxOf { it.right }, sheets.maxOf { it.bottom })
    }

    fun hit(position: Offset): StackHit? {
        fun label(rect: Rect, start: Boolean) = rect.contains(position) &&
            position.y >= rect.bottom - labelSize.height &&
            if (start) position.x <= rect.left + labelSize.width else position.x >= rect.right - labelSize.width
        areas.forEachIndexed { i, (note, rect, sheets) ->
            if (sheets.any { it.contains(position) }) {
                val carried = if (i == 0) card.subtasks else card.subtasks.carriedBy(i - 1)
                return StackHit(note, rect.topLeft, carried, note.subtaskCount > 0 && label(rect, start = i == 0))
            }
        }
        return null
    }
}

private data class NoteArea(
    val note: BoardCard,
    val rect: Rect,
    val sheets: List<Rect>,
)

private val COLUMNS = BoardColumn.entries

private const val HEADER_CONTENT_TYPE = "header"
private const val FILLER_CONTENT_TYPE = "filler"
private val GROUP_HEADER_SIZE = 24.sp
private val GROUP_HEADER_GAP = 8.dp
private val GROUP_HEADER_INSET = 8.dp
private const val HIDDEN_ALPHA = 0.7f
private const val UNDERLINE_SEED = 11

private val LONG_PRESS_TYPES = setOf(PointerType.Touch, PointerType.Stylus, PointerType.Eraser)

private val MIN_TITLE_WIDTH = 160.dp
private val TOOLBAR_MARGIN = 16.dp

@Composable
private fun Whiteboard(
    state: BoardViewModel.State,
    settingsLoaded: Boolean,
    onDrop: (BoardDrop) -> Unit,
    onCardClick: ((BoardCard) -> Unit)?,
    onToggleSubtasks: ((BoardCard) -> Unit)?,
    onToggleGroup: (BoardColumn, Long) -> Unit,
    title: String?,
    titleTint: Int,
    onMenuClick: (() -> Unit)?,
    actions: (@Composable () -> Unit)?,
    onNewTask: (() -> Unit)? = null,
    onSort: (() -> Unit)? = null,
    onBoardTap: (() -> Unit)? = null,
    openWhileDragging: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val currentOnBoardTap by rememberUpdatedState(onBoardTap)
    val currentOpenWhileDragging by rememberUpdatedState(openWhileDragging)
    val cardPresses = remember { mutableSetOf<PointerId>() }
    val scrollStops = remember { mutableSetOf<PointerId>() }
    var drag by remember { mutableStateOf<Drag?>(null) }
    var move by remember { mutableStateOf<Move?>(null) }
    var hover by remember { mutableStateOf<Hover?>(null) }
    val raised = remember { { hover?.stack } }
    val pointer = remember { mutableStateOf(Offset.Zero) }
    val pointers = remember { mutableMapOf<PointerId, Offset>() }
    var actionsWidth by remember { mutableIntStateOf(0) }
    val gridStates = COLUMNS.associateWith { rememberLazyStaggeredGridState() }
    val palette = boardPalette()
    val themeColor = rememberThemeColor(titleTint)
    val boardSettings = LocalBoardSettings.current
    val textScale = boardSettings.textSize.scale
    val noteScale = boardSettings.noteSize.scale
    BoxWithConstraints(
        modifier = modifier
            .background(palette.board)
    ) {
        if (actions != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(3f)
                    .padding(top = 12.dp, end = 12.dp)
                    .onSizeChanged { actionsWidth = it.width }
            ) {
                actions()
            }
        }
        if (title != null && settingsLoaded) {
            val actionsInset = with(LocalDensity.current) { actionsWidth.toDp() } + 8.dp
            val centered = maxWidth - actionsInset * 2 >= MIN_TITLE_WIDTH
            val titleInk = Color(themeColor.primaryColor)
            Box(
                modifier = Modifier
                    .align(if (centered) Alignment.TopCenter else Alignment.TopStart)
                    .zIndex(3f)
                    .padding(
                        top = 12.dp,
                        start = if (centered) actionsInset else 12.dp,
                        end = actionsInset,
                    ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = title,
                        color = titleInk,
                        fontFamily = boardSettings.font.family,
                        fontWeight = FontWeight.Bold,
                        fontSize = 40.sp * boardSettings.textSize.scale,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
        if (state.loading || !settingsLoaded) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
            return@BoxWithConstraints
        }
        val density = LocalDensity.current
        val bottomInset = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).getBottom(density)
        val geometry = remember(constraints.maxWidth, constraints.maxHeight, bottomInset, title != null, textScale, noteScale, density) {
            BoardGeometry(
                width = constraints.maxWidth.toFloat(),
                height = constraints.maxHeight.toFloat(),
                bottomInset = bottomInset.toFloat(),
                hasTitle = title != null,
                textScale = textScale,
                noteScale = noteScale,
                density = density,
            )
        }
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val stickyWidth = with(density) { geometry.stickyWidth.toDp() }
        val stickyHeight = with(density) { geometry.stickyHeight.toDp() }
        val latestGeometry by rememberUpdatedState(geometry)
        val latestRtl by rememberUpdatedState(rtl)
        val latestState by rememberUpdatedState(state)
        val latestOnDrop by rememberUpdatedState(onDrop)
        val latestOnCardClick by rememberUpdatedState(onCardClick)
        val latestOnToggleSubtasks by rememberUpdatedState(onToggleSubtasks)
        val open = remember(onCardClick != null) {
            if (onCardClick != null) {
                { card: BoardCard ->
                    hover = null
                    if (drag == null || currentOpenWhileDragging) latestOnCardClick?.invoke(card)
                    Unit
                }
            } else {
                null
            }
        }
        val toggle = remember(onToggleSubtasks != null) {
            if (onToggleSubtasks != null) { card: BoardCard -> latestOnToggleSubtasks?.invoke(card); Unit } else null
        }

        val latestOpen by rememberUpdatedState(open)
        val latestToggle by rememberUpdatedState(toggle)
        LaunchedEffect(open, toggle) { hover = null }

        fun action(hit: StackHit) = if (hit.label) latestToggle else latestOpen

        fun board(position: Offset) =
            if (latestRtl) Offset(latestGeometry.width - position.x, position.y) else position

        val current = drag
        val movingIds = current?.let { drag -> (listOf(drag.card) + drag.carried).map { it.id }.toSet() }.orEmpty()
        val shownMove = move
        val columns = if (current != null && shownMove != null) {
            state.afterDrop(state.drop(current, shownMove))
        } else {
            state.columns
        }
        val latestColumns by rememberUpdatedState(columns)

        fun target(active: Drag, previous: Move?): Move? {
            val geometry = latestGeometry
            val state = latestState
            val center = board(active.center(pointer.value, geometry))
            val column = geometry.column(center.x)
            if (active.card.isSubtask && column == active.from) {
                if (!state.canReorderSubtasks || column == BoardColumn.DONE) return null
                val root = latestColumns[column].orEmpty()
                    .firstOrNull { root -> root.subtasks.any { it.id == active.card.id } }
                    ?: return null
                val info = gridStates.getValue(column).layoutInfo
                val item = info.visibleItemsInfo.firstOrNull { it.key == root.id } ?: return null
                val x = center.x - geometry.columnX(column.ordinal)
                val y = center.y - geometry.clipTop + info.viewportStartOffset - item.offset.y
                if (geometry.lane(x) != item.lane || y < 0 || y > item.size.height + geometry.subtaskStep) {
                    return null
                }
                val next = root.subtaskSlot(active, ghostTop = y - geometry.stickyHeight / 2, step = geometry.subtaskStep)
                return Move(column, null, SubtaskSlot(next))
            }
            val index = when {
                column == active.from && (!state.canReorder || column == BoardColumn.DONE) -> state.indexOf(active)
                column == BoardColumn.DONE -> 0
                !state.canReorder || active.card.isSubtask -> state.sortedIndex(active.card, column)
                else -> {
                    val shown = latestColumns[column].orEmpty()
                    val placeholder = shown.indexOfFirst { it.id == active.card.id }
                    fun others(index: Int) = if (placeholder in 0 until index) index - 1 else index
                    val info = gridStates.getValue(column).layoutInfo
                    val x = center.x - geometry.columnX(column.ordinal)
                    val y = center.y - geometry.clipTop + info.viewportStartOffset
                    val lane = geometry.lane(x)
                    val items = info.visibleItemsInfo.filter { it.lane == lane && it.contentType != FILLER_CONTENT_TYPE }
                    val under = items.firstOrNull { y >= it.offset.y && y < it.offset.y + it.size.height }
                    if (under?.key == active.card.id) return previous?.takeIf { it.column == column }
                    if (under != null) {
                        others(if (y < under.offset.y + under.size.height / 2) under.index else under.index + 1)
                    } else {
                        val cards = items.filter { it.key != active.card.id }
                        cards.lastOrNull { it.offset.y + it.size.height / 2 <= y }?.let { others(it.index + 1) }
                            ?: cards.firstOrNull()?.let { others(it.index) }
                            ?: return previous?.takeIf { it.column == column } ?: Move(column, null)
                    }
                }
            }
            val next = state.cards(column).filterNot { it.id == active.card.id }.getOrNull(index)?.id
            return Move(column, next)
        }

        fun startDrag(column: BoardColumn, hit: StackHit, local: Offset, pointerId: PointerId): Boolean {
            if (drag != null || !latestState.canDrag(hit.card)) return false
            val grab = local - hit.origin
            pointer.value = pointers[pointerId] ?: pointer.value
            move = if (hit.card.isSubtask) {
                null
            } else {
                val cards = latestState.cards(column)
                val index = cards.indexOfFirst { it.id == hit.card.id }
                if (index < 0) null else Move(column, cards.getOrNull(index + 1)?.id)
            }
            drag = Drag(
                card = hit.card,
                carried = hit.carried,
                from = column,
                grab = if (latestRtl) Offset(latestGeometry.stickyWidth - grab.x, grab.y) else grab,
                pointerId = pointerId,
            )
            hover = null
            return true
        }

        fun endDrag() {
            val finished = drag ?: return
            val target = target(finished, move)
            drag = null
            move = null
            val state = latestState
            val fromIndex = state.indexOf(finished)
            if (target == null || (!finished.card.isSubtask && fromIndex < 0)) return
            val drop = state.drop(finished, target)
            if (target.subtask != null) {
                if (state.cards(finished.from).siblingsAround(finished.card.id)?.second?.firstOrNull() == target.subtask.next) return
            } else if (target.column == finished.from && drop.next?.id == state.cards(finished.from).getOrNull(fromIndex + 1)?.id) {
                return
            }
            latestOnDrop(drop)
        }

        val dragging = current != null
        LaunchedEffect(dragging) {
            if (!dragging) return@LaunchedEffect
            val edge = with(density) { 64.dp.toPx() }
            val speed = with(density) { AUTO_SCROLL_SPEED.toPx() }
            var topArmed = false
            var bottomArmed = false
            var lastFrame = withFrameNanos { it }
            while (true) {
                val frame = withFrameNanos { it }
                val delta = speed * ((frame - lastFrame) / 1_000_000_000f).coerceAtMost(MAX_FRAME_SECONDS)
                lastFrame = frame
                val active = drag ?: break
                move = target(active, move)
                val geometry = latestGeometry
                val position = pointer.value
                val column = geometry.column(board(active.center(position, geometry)).x)
                val nearTop = position.y < geometry.clipTop + edge
                val nearBottom = position.y > geometry.height - geometry.bottomInset - edge
                when {
                    nearTop && topArmed -> gridStates.getValue(column).dispatchRawDelta(-delta)
                    nearBottom && bottomArmed -> gridStates.getValue(column).dispatchRawDelta(delta)
                }
                if (!nearTop) topArmed = true
                if (!nearBottom) bottomArmed = true
            }
        }

        Canvas(Modifier.fillMaxSize().graphicsLayer { if (rtl) scaleX = -1f }) {
            drawMarkerLines(geometry, palette.marker)
        }
        COLUMNS.forEach { column ->
            ColumnHeader(
                column = column,
                geometry = geometry,
                density = density,
            )
        }

        val viewportWidth = with(density) { geometry.columnWidth.toDp() }
        val viewportHeight = with(density) { (geometry.height - geometry.clipTop).coerceAtLeast(0f).toDp() }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach {
                                if (it.pressed) pointers[it.id] = it.position else pointers.remove(it.id)
                                if (it.changedToDownIgnoreConsumed() && gridStates.values.any { grid -> grid.isScrollInProgress }) {
                                    scrollStops.add(it.id)
                                }
                            }
                            val active = drag ?: continue
                            val change = event.changes.firstOrNull { it.id == active.pointerId } ?: continue
                            pointer.value = change.position
                            change.consume()
                            if (!change.pressed) endDrag()
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                        val blocked = down.id in cardPresses || down.id in scrollStops
                        cardPresses.clear()
                        scrollStops.clear()
                        if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) {
                            return@awaitEachGesture
                        }
                        val up = awaitReleaseOnFinalPass(down.id) ?: return@awaitEachGesture
                        if (!blocked &&
                            (up.position - down.position).getDistance() <= viewConfiguration.touchSlop &&
                            up.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis
                        ) {
                            currentOnBoardTap?.invoke()
                        }
                    }
                }
        ) {
            val dark = isDarkBoard()
            val headerInk = MaterialTheme.colorScheme.onSurface
            COLUMNS.forEach { column ->
                val gridState = gridStates.getValue(column)
                val label = columnTitle(column)
                NoteColumn(
                    groups = state.groups(column, columns[column].orEmpty()),
                    geometry = geometry,
                    state = gridState,
                    raised = raised,
                    moving = { it in movingIds },
                    headerTitle = { state.headers[it] },
                    headerInk = { header ->
                        state.headerColors[header]
                            ?.let { Color(ColorProvider.getColor(it, isDark = dark, adjust = true)) }
                            ?: headerInk
                    },
                    isCollapsed = { state.isCollapsed(column, it) },
                    onToggleGroup = { onToggleGroup(column, it) },
                    extraBottom = if (onNewTask != null) FloatingToolbarDefaults.ContainerSize + TOOLBAR_MARGIN else 0.dp,
                    modifier = Modifier
                        .offset { IntOffset(geometry.columnX(column.ordinal).roundToInt(), geometry.clipTop.roundToInt()) }
                        .size(viewportWidth, viewportHeight)
                        .clip(geometry.columnClips[column.ordinal])
                        .semantics { contentDescription = label },
                ) { item ->
                    when (item.id) {
                        in movingIds -> Placeholder(
                            stickyWidth,
                            with(density) { geometry.height(item).toDp() },
                            palette,
                        )
                        else -> {
                            val shape by rememberUpdatedState(remember(item, geometry) { geometry.shape(item) })
                            val hovered by remember(item.id) {
                                derivedStateOf { hover?.takeIf { it.stack == item.id }?.note }
                            }
                            DisposableEffect(item.id) {
                                onDispose { if (hover?.stack == item.id) hover = null }
                            }
                            LaunchedEffect(item) {
                                val current = hover?.takeIf { it.stack == item.id } ?: return@LaunchedEffect
                                val note = (listOf(item) + item.subtasks).firstOrNull { it.id == current.note }
                                if (note == null || (current.label && note.subtaskCount == 0)) hover = null
                            }
                            fun local(position: Offset) =
                                if (latestRtl) Offset(shape.reach.x - position.x, position.y) else position
                            fun hoverAt(position: Offset) {
                                if (drag != null) return
                                val hit = shape.hit(local(position))?.takeIf { action(it) != null }
                                hover = when {
                                    hit != null -> Hover(item.id, hit.card.id, hit.label)
                                    hover?.stack == item.id -> null
                                    else -> hover
                                }
                            }
                            NoteStack(
                                card = item,
                                geometry = geometry,
                                stickyWidth = stickyWidth,
                                stickyHeight = stickyHeight,
                                ghosts = movingIds,
                                palette = palette,
                                onOpen = open,
                                onToggle = toggle,
                                hovered = hovered,
                                reach = shape.reach,
                                input = Modifier
                                    .pointerHoverIcon(if (hovered != null) PointerIcon.Hand else PointerIcon.Default)
                                    .pointerInput(item.id) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull() ?: continue
                                                when (event.type) {
                                                    PointerEventType.Enter, PointerEventType.Move -> {
                                                        if (!change.pressed) hoverAt(change.position)
                                                    }
                                                    PointerEventType.Release -> {
                                                        if (change.type !in LONG_PRESS_TYPES && !change.isConsumed) {
                                                            hoverAt(change.position)
                                                        }
                                                    }
                                                    PointerEventType.Exit -> {
                                                        if (hover?.stack == item.id) hover = null
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    .pointerInput(item.id) {
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) {
                                                return@awaitEachGesture
                                            }
                                            val origin = local(down.position)
                                            val hit = shape.hit(origin) ?: return@awaitEachGesture
                                            cardPresses.add(down.id)
                                            fun tap() {
                                                if (!hit.label) {
                                                    currentEvent.changes.firstOrNull { it.id == down.id }?.consume()
                                                }
                                                action(hit)?.invoke(hit.card)
                                            }
                                            fun released(): Boolean {
                                                val up = currentEvent.changes.firstOrNull { it.id == down.id } ?: return false
                                                return up.changedToUpIgnoreConsumed() && !up.isConsumed &&
                                                    (up.position - down.position).getDistance() <= viewConfiguration.touchSlop
                                            }
                                            if (down.type in LONG_PRESS_TYPES) {
                                                val press = awaitLongPressOrCancellation(down.id)?.takeIf {
                                                    (it.position - down.position).getDistance() <= viewConfiguration.touchSlop
                                                }
                                                if (press == null) {
                                                    if (released()) tap()
                                                    return@awaitEachGesture
                                                }
                                                if (startDrag(column, hit, origin, press.id)) {
                                                    press.consume()
                                                } else {
                                                    waitForUpOrCancellation()?.consume()
                                                }
                                            } else {
                                                val start = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                                                    if (startDrag(column, hit, origin, change.id)) {
                                                        change.consume()
                                                    }
                                                }
                                                if (start == null && released()) tap()
                                            }
                                        }
                                    },
                            )
                        }
                    }
                }
            }
        }
        if (onNewTask != null) {
            FloatingToolbar(
                showMenuButton = onMenuClick != null,
                onMenuClick = { onMenuClick?.invoke() },
                onSortClick = { onSort?.invoke() },
                showSortButton = onSort != null,
                onAddClick = onNewTask,
                fabContainerColor = Color(themeColor.primaryColor),
                fabContentColor = Color(themeColor.onPrimaryColor),
                filterTint = titleTint,
                modifier = Modifier
                    .zIndex(3f)
                    .align(Alignment.BottomCenter)
                    .padding(bottom = with(density) { geometry.bottomInset.toDp() } + TOOLBAR_MARGIN),
            )
        }
        if (current != null) {
            val group = current.group()
            val height = geometry.height(group)
            NoteStack(
                card = group,
                geometry = geometry,
                stickyWidth = stickyWidth,
                stickyHeight = stickyHeight,
                ghosts = emptySet(),
                palette = palette,
                lifted = true,
                modifier = Modifier
                    .zIndex(4f)
                    .absoluteOffset { (pointer.value - current.grab).round() }
                    .graphicsLayer {
                        scaleX = LIFT_SCALE
                        scaleY = LIFT_SCALE
                        transformOrigin = TransformOrigin(current.grab.x / geometry.stickyWidth, current.grab.y / height)
                    },
            )
        }
    }
}

@Composable
private fun NoteColumn(
    groups: List<Pair<Long?, List<BoardCard>>>,
    geometry: BoardGeometry,
    state: LazyStaggeredGridState,
    raised: () -> Long?,
    moving: (Long) -> Boolean,
    headerTitle: (Long) -> String?,
    headerInk: (Long) -> Color,
    isCollapsed: (Long) -> Boolean,
    onToggleGroup: (Long) -> Unit,
    modifier: Modifier,
    extraBottom: Dp = 0.dp,
    content: @Composable (BoardCard) -> Unit,
) = with(geometry) {
    val atTop by remember(state) {
        derivedStateOf { state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0 }
    }
    if (atTop) {
        remember(groups) { state.requestScrollToItem(0) }
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(lanes),
        state = state,
        contentPadding = PaddingValues(
            start = laneStart.toDp(),
            end = laneStart.toDp(),
            top = (areaTop - clipTop).toDp(),
            bottom = (padding + bottomInset).toDp() + extraBottom,
        ),
        verticalItemSpacing = spacing.toDp(),
        horizontalArrangement = Arrangement.spacedBy(spacing.toDp()),
        modifier = modifier,
    ) {
        groups.forEachIndexed { index, (value, group) ->
            val title = value?.let(headerTitle)
            val collapsed = value != null && title != null && isCollapsed(value)
            if (value != null && title != null) {
                item(
                    key = "header-$value",
                    contentType = HEADER_CONTENT_TYPE,
                    span = StaggeredGridItemSpan.FullLine,
                ) {
                    SortGroupHeader(
                        title = title,
                        ink = headerInk(value),
                        collapsed = collapsed,
                        hidden = if (collapsed) group.filterNot { moving(it.id) }.sumOf { 1 + it.subtaskCount } else 0,
                        onClick = { onToggleGroup(value) },
                        modifier = Modifier
                            .animateItem()
                            .padding(top = if (index == 0) 0.dp else GROUP_HEADER_GAP),
                    )
                }
            }
            val shown = group.filterNot { collapsed && !moving(it.id) }
            shown.forEach { card ->
                item(key = card.id) {
                    val isRaised by remember(card.id) { derivedStateOf { raised() == card.id } }
                    var settling by remember(card.id) { mutableStateOf(false) }
                    LaunchedEffect(isRaised) {
                        if (isRaised) {
                            settling = true
                        } else if (settling) {
                            delay(HOVER_MILLIS.toLong())
                            settling = false
                        }
                    }
                    val z = when {
                        isRaised -> 2f
                        settling -> 1f
                        else -> 0f
                    }
                    Box(Modifier.zIndex(z).animateItem()) { content(card) }
                }
            }
            if (index == groups.lastIndex && value != null && title != null && shown.size in 1 until lanes) {
                repeat(lanes - shown.size) {
                    item(key = "filler-$it", contentType = FILLER_CONTENT_TYPE) { Spacer(Modifier.fillMaxWidth()) }
                }
            }
        }
    }
}

@Composable
private fun SortGroupHeader(
    title: String,
    ink: Color,
    collapsed: Boolean,
    hidden: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = LocalBoardSettings.current
    val expand = stringResource(Res.string.expand_group)
    val collapse = stringResource(Res.string.collapse_group)
    val maxFontSize = GROUP_HEADER_SIZE * settings.textSize.scale
    val style = TextStyle(
        color = ink,
        fontFamily = settings.font.family,
        fontWeight = FontWeight.Bold,
        fontSize = maxFontSize,
    )
    val lineHeight = with(LocalDensity.current) { (maxFontSize * HEADER_LINE_HEIGHT.value).toDp() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val inset = GROUP_HEADER_INSET.roundToPx()
                val placeable = measurable.measure(
                    constraints.copy(
                        minWidth = constraints.minWidth + 2 * inset,
                        maxWidth = constraints.maxWidth + 2 * inset,
                    )
                )
                layout(placeable.width - 2 * inset, placeable.height) { placeable.place(-inset, 0) }
            }
            .clip(RoundedCornerShape(GROUP_HEADER_INSET))
            .clickable(onClick = onClick)
            .padding(horizontal = GROUP_HEADER_INSET, vertical = 2.dp)
            .semantics(mergeDescendants = true) {
                heading()
                onClick(label = if (collapsed) expand else collapse) { onClick(); true }
            },
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = lineHeight),
        ) {
            Text(
                text = title,
                style = style,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = MIN_HEADER_SIZE, maxFontSize = maxFontSize),
            )
        }
        if (collapsed && hidden > 0) {
            val description = pluralStringResource(Res.plurals.task_count, hidden, hidden)
            Text(
                text = stringResource(Res.string.hidden_task_count, formatNumber(hidden)),
                style = style.copy(fontWeight = FontWeight.Normal, color = ink.copy(alpha = HIDDEN_ALPHA)),
                maxLines = 1,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .semantics { contentDescription = description },
            )
        }
    }
}

@Composable
private fun NoteStack(
    card: BoardCard,
    geometry: BoardGeometry,
    stickyWidth: Dp,
    stickyHeight: Dp,
    ghosts: Set<Long>,
    palette: BoardPalette,
    modifier: Modifier = Modifier,
    lifted: Boolean = false,
    onOpen: ((BoardCard) -> Unit)? = null,
    onToggle: ((BoardCard) -> Unit)? = null,
    hovered: Long? = null,
    reach: Offset = Offset.Zero,
    input: Modifier? = null,
) {
    val density = LocalDensity.current
    val height = with(density) { geometry.height(card).toDp() }
    Box(modifier.size(stickyWidth, height)) {
        card.subtasks.indices.reversed().forEach { i ->
            val subtask = card.subtasks[i]
            val indent = geometry.indent(subtask)
            val width = with(density) { (geometry.stickyWidth - indent).toDp() }
            val offset = Modifier.offset { Offset(indent, (i + 1) * geometry.subtaskStep).round() }
            key(subtask.id) {
                if (subtask.id in ghosts) {
                    Placeholder(width, stickyHeight, palette, offset)
                } else {
                    StickyNote(
                        card = subtask,
                        width = width,
                        height = stickyHeight,
                        lifted = false,
                        textAtBottom = true,
                        modifier = offset,
                        hovered = hovered == subtask.id,
                        interactive = input != null,
                        onOpen = onOpen,
                        onToggle = onToggle,
                    )
                }
            }
        }
        StickyNote(
            card = card,
            width = stickyWidth,
            height = stickyHeight,
            lifted = lifted,
            hovered = hovered == card.id,
            interactive = input != null,
            onOpen = onOpen,
            onToggle = onToggle,
        )
        if (input != null) {
            Box(
                Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(with(density) { reach.x.toDp() }, with(density) { reach.y.toDp() })
                    .then(input)
            )
        }
    }
}

private fun Drag.center(pointer: Offset, geometry: BoardGeometry) =
    pointer - grab + Offset(geometry.stickyWidth / 2, geometry.stickyHeight / 2)

private fun BoardCard.subtaskSlot(drag: Drag, ghostTop: Float, step: Float): Long? {
    val index = subtasks.indexOfFirst { it.id == drag.card.id }
    val level = subtasks[index].level
    val moving = (listOf(drag.card) + drag.carried).mapTo(HashSet()) { it.id }
    val start = (index - 1 downTo 0).firstOrNull { subtasks[it].level < level }?.plus(1) ?: 0
    val end = (index + 1 until subtasks.size).firstOrNull { subtasks[it].level < level } ?: subtasks.size
    return (start until end)
        .filter { subtasks[it].level == level && subtasks[it].id !in moving }
        .firstOrNull { (it + 1) * step + step / 2 > ghostTop }
        ?.let { subtasks[it].id }
}

private fun BoardViewModel.State.drop(drag: Drag, move: Move): BoardDrop {
    if (move.subtask != null) {
        return BoardDrop(drag.card, move.column, null, null, drag.carried, move.subtask)
    }
    val others = cards(move.column).filterNot { it.id == drag.card.id }
    val index = move.index(others)
    return BoardDrop(drag.card, move.column, others.getOrNull(index - 1), others.getOrNull(index), drag.carried)
}

private fun BoardViewModel.State.indexOf(drag: Drag) =
    cards(drag.from).indexOfFirst { it.id == drag.card.id }

private fun BoardViewModel.State.sortedIndex(card: BoardCard, column: BoardColumn): Int {
    val position = order[card.id] ?: return cards(column).count { it.id != card.id }
    return cards(column).count { it.id != card.id && (order[it.id] ?: Int.MAX_VALUE) < position }
}

private fun Drag.group(): BoardCard {
    val base = card.level
    return card.copy(level = 0, subtasks = carried.map { it.copy(level = it.level - base) })
}

@Composable
private fun ColumnHeader(
    column: BoardColumn,
    geometry: BoardGeometry,
    density: Density,
) {
    val title = columnTitle(column)
    val x = geometry.columnX(column.ordinal)
    val settings = LocalBoardSettings.current
    val fontFamily = settings.font.family
    val maxFontSize = 34.sp * settings.textSize.scale
    val band = with(density) { (maxFontSize * HEADER_LINE_HEIGHT.value).toPx() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset { IntOffset(x.roundToInt(), geometry.headerTop.roundToInt()) }
            .width(with(density) { geometry.columnWidth.toDp() })
            .height(with(density) { band.toDp() })
            .padding(horizontal = 12.dp)
            .clearAndSetSemantics { },
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            lineHeight = HEADER_LINE_HEIGHT,
            autoSize = TextAutoSize.StepBased(minFontSize = MIN_HEADER_SIZE, maxFontSize = maxFontSize),
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

@Composable
private fun columnTitle(column: BoardColumn) = when (column) {
    BoardColumn.TODO -> stringResource(Res.string.board_column_todo)
    BoardColumn.IN_PROGRESS -> stringResource(Res.string.board_column_in_progress)
    BoardColumn.DONE -> stringResource(Res.string.done)
}

private fun Modifier.openable(
    onOpen: (() -> Unit)?,
    toggle: CustomAccessibilityAction?,
    interactions: MutableInteractionSource,
    pressed: MutableSet<Key>,
): Modifier {
    val merged = semantics(mergeDescendants = true) {
        if (onOpen != null) {
            onClick {
                onOpen()
                true
            }
        }
        if (toggle != null) {
            customActions = listOf(toggle)
        }
    }
    val primary = onOpen ?: toggle?.let { { it.action() } } ?: return merged
    return merged
        .onKeyEvent { event ->
            if (event.key !in OPEN_KEYS) return@onKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> pressed.add(event.key)
                KeyEventType.KeyUp -> if (pressed.remove(event.key)) primary()
            }
            true
        }
        .onFocusChanged { if (!it.isFocused) pressed.clear() }
        .focusable(interactionSource = interactions)
}

private val OPEN_KEYS = setOf(Key.Enter, Key.NumPadEnter, Key.Spacebar)

private const val HOVER_MILLIS = 150

private val HEADER_LINE_HEIGHT = 1.15.em

private val MIN_HEADER_SIZE = 10.sp

private const val LIFT_SCALE = 1.06f

private val AUTO_SCROLL_SPEED = 720.dp

private const val MAX_FRAME_SECONDS = 0.05f

@Composable
internal fun StickyNotePreview(title: String, settings: BoardSettings, width: Dp) {
    CompositionLocalProvider(LocalBoardSettings provides settings) {
        StickyNote(
            card = BoardCard(TaskContainer(Task(title = title)), color = 0),
            width = width * settings.noteSize.scale,
            height = STICKY_HEIGHT * settings.noteSize.scale,
            lifted = false,
        )
    }
}

@Composable
private fun StickyNote(
    card: BoardCard,
    width: Dp,
    height: Dp,
    lifted: Boolean,
    modifier: Modifier = Modifier,
    textAtBottom: Boolean = false,
    hovered: Boolean = false,
    interactive: Boolean = false,
    onOpen: ((BoardCard) -> Unit)? = null,
    onToggle: ((BoardCard) -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val latestCard by rememberUpdatedState(card)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val paper = stickyColor(card.color, isDarkBoard())
    val title = card.task.title?.takeIf { it.isNotBlank() }
    val hover by animateFloatAsState(
        targetValue = if (hovered && !lifted) 1f else 0f,
        animationSpec = tween(durationMillis = HOVER_MILLIS),
    )
    val settings = LocalBoardSettings.current
    val tilt = remember(card.id) { tilt(card.id) }
    val children = card.subtaskCount
    val layers = card.pileLayers()
    val toggleLabel = stringResource(
        if (card.subtasksExpanded) Res.string.collapse_subtasks else Res.string.expand_subtasks
    )
    val toggle = remember(onToggle, children > 0, toggleLabel) {
        onToggle?.takeIf { children > 0 }?.let {
            CustomAccessibilityAction(toggleLabel) {
                it(latestCard)
                true
            }
        }
    }
    val pressed = remember { mutableSetOf<Key>() }
    val openable = remember(interactive, onOpen, toggle) {
        if (!interactive) {
            Modifier
        } else {
            Modifier.openable(onOpen?.let { { it(latestCard) } }, toggle, interactions, pressed)
        }
    }
    val padding = 10.dp
    val lineHeight = STICKY_LINE_HEIGHT * settings.textSize.scale
    val chipRow = !textAtBottom && children > 0
    val lines = with(LocalDensity.current) {
        val chips = if (chipRow) CHIP_ROW_HEIGHT else 0.dp
        ((height - padding * 2 - chips).toPx() / lineHeight.toPx()).toInt().coerceIn(1, 4)
    }
    Box(
        modifier = modifier
            .then(openable)
            .size(width, height)
            .graphicsLayer {
                rotationZ = if (lifted) 0f else tilt * (1 - 0.5f * hover)
                scaleX = 1f + 0.03f * hover
                scaleY = 1f + 0.03f * hover
                translationY = -2.dp.toPx() * hover
                clip = false
            },
    ) {
        val dark = isDarkBoard()
        for (depth in layers downTo 1) {
            val layer = (card.pileColors.getOrNull(depth - 1) ?: card.pileColors.lastOrNull())
                ?.let { stickyColor(it, dark) }
                ?: paper
            Box(
                Modifier
                    .size(width, height)
                    .graphicsLayer {
                        translationX = PILE_STEP_X.toPx() * depth * if (rtl) -1 else 1
                        translationY = PILE_STEP_Y.toPx() * depth
                        rotationZ = PILE_TILTS[depth] * if (rtl) -1 else 1
                        shadowElevation = 3.dp.toPx()
                        shape = RectangleShape
                    }
                    .background(layer.paperBrush()),
            )
        }
        Box(
            modifier = Modifier
                .size(width, height)
                .graphicsLayer {
                    shadowElevation = if (lifted) 18.dp.toPx() else (3 + 5 * hover).dp.toPx()
                    shape = RectangleShape
                    clip = false
                }
                .background(paper.paperBrush())
                .then(if (focused && !lifted) Modifier.border(2.dp, paper.ink().copy(alpha = 0.7f)) else Modifier)
                .padding(horizontal = STICKY_PADDING_X, vertical = padding),
        ) {
            Text(
                text = title ?: stringResource(Res.string.no_title),
                color = if (title != null) paper.ink() else paper.ink().copy(alpha = 0.6f),
                fontFamily = settings.font.family,
                fontSize = STICKY_TEXT_SIZE * settings.textSize.scale,
                lineHeight = lineHeight,
                maxLines = if (textAtBottom) 1 else lines,
                overflow = TextOverflow.Ellipsis,
                modifier = when {
                    textAtBottom -> Modifier
                        .align(Alignment.BottomStart)
                        .padding(end = if (children > 0) TOGGLE_RESERVED else 0.dp)
                    chipRow -> Modifier
                        .align(Alignment.CenterStart)
                        .padding(bottom = CHIP_ROW_HEIGHT)
                    else -> Modifier.align(Alignment.CenterStart)
                },
            )
            if (children > 0) {
                SubtaskToggle(
                    count = children,
                    expanded = card.subtasksExpanded,
                    ink = paper.ink(),
                    modifier = Modifier.align(if (chipRow) Alignment.BottomStart else Alignment.BottomEnd),
                )
            }
        }
    }
}

@Composable
private fun SubtaskToggle(count: Int, expanded: Boolean, ink: Color, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .border(1.dp, ink.copy(alpha = 0.6f), MaterialTheme.shapes.small)
            .padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
    ) {
        Text(
            text = formatNumber(count),
            color = ink,
            style = MaterialTheme.typography.labelMedium,
        )
        SymbolIcon(
            if (expanded) TasksIcons.KEYBOARD_ARROW_UP else TasksIcons.KEYBOARD_ARROW_DOWN,
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun Placeholder(width: Dp, height: Dp, palette: BoardPalette, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width, height)
            .drawBehind {
                val stroke = 2.dp.toPx()
                drawRect(palette.board)
                drawRoundRect(
                    color = palette.marker.copy(alpha = 0.35f),
                    topLeft = Offset(stroke, stroke),
                    size = Size(size.width - 2 * stroke, size.height - 2 * stroke),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                    style = Stroke(
                        width = stroke,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx())),
                    ),
                )
            },
    )
}

private fun DrawScope.drawMarkerLines(geometry: BoardGeometry, marker: Color) {
    val width = geometry.markerWidth
    val inset = 8.dp.toPx()
    drawMarkerStroke(geometry.underlineStroke, marker, width)
    for (i in 1 until COLUMNS.size) {
        val x = geometry.columnX(i)
        drawMarkerStroke(
            markerPoints(
                start = Offset(x + (i - 2) * 2.dp.toPx(), geometry.headerTop - inset),
                end = Offset(x + i * 3.dp.toPx(), geometry.height - geometry.padding + inset),
                seed = 17 * i,
            ),
            marker,
            width,
        )
    }
}

private fun Density.markerPoints(start: Offset, end: Offset, seed: Int): List<Offset> {
    val random = Random(seed)
    val delta = end - start
    val length = delta.getDistance()
    if (length <= 0f) return emptyList()
    val direction = delta / length
    val normal = Offset(-direction.y, direction.x)
    val count = max(2, (length / 32.dp.toPx()).toInt())
    val wobble = 1.3.dp.toPx()
    var drift = 0f
    return (0..count).map { i ->
        if (i > 0) {
            drift = drift * 0.55f + (random.nextFloat() * 2 - 1) * wobble
        }
        start + direction * (length * i / count) + normal * drift
    }
}

private fun Path.smoothTo(points: List<Offset>) {
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) {
        val mid = (points[i - 1] + points[i]) / 2f
        quadraticTo(points[i - 1].x, points[i - 1].y, mid.x, mid.y)
    }
    lineTo(points.last().x, points.last().y)
}

private fun DrawScope.drawMarkerStroke(points: List<Offset>, color: Color, width: Float) {
    if (points.isEmpty()) return
    drawPath(
        Path().apply { smoothTo(points) },
        color,
        style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

internal fun stickyColor(color: Int, dark: Boolean): Color = when {
    dark -> Color(tonalColor(if (color == 0) StickyYellow.toArgb() else color, ColorTone.DARK_CHIP))
    color == 0 -> StickyYellow
    else -> lerp(Color(color).copy(alpha = 1f), Color.White, 0.35f)
}

@Composable
internal fun isDarkBoard() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

internal fun Color.paperBrush() = Brush.verticalGradient(
    0f to lerp(this, Color.Black, 0.07f),
    0.18f to this,
    0.85f to this,
    1f to lerp(this, Color.Black, 0.04f),
)

internal fun Color.ink() = Color(contentColor(toArgb()))

private fun tilt(id: Long) = ((id * 37 % 9).toInt() - 4) * 0.55f

private val PILE_TILTS = floatArrayOf(-1.5f, 2.5f, -3.5f)

private val PILE_STEP_X = 5.dp
private val PILE_STEP_Y = 6.dp

private fun BoardCard.pileLayers() = when {
    subtasksExpanded || subtaskCount <= 0 -> 0
    else -> subtaskCount.coerceAtMost(MAX_PILE_LAYERS)
}

private val STICKY_PADDING_X = 12.dp
private val TOGGLE_RESERVED = 56.dp
private val CHIP_ROW_HEIGHT = 28.dp
private const val MAX_INDENT_LEVELS = 3

private data class BoardPalette(
    val board: Color,
    val marker: Color,
)

@Composable
private fun boardPalette(): BoardPalette {
    val colors = MaterialTheme.colorScheme
    return BoardPalette(
        board = colors.surfaceContainerLow,
        marker = colors.onSurface.copy(alpha = 0.85f),
    )
}

private val StickyYellow = Color(0xFFFFF27A)

internal val STICKY_HEIGHT = 132.dp
internal val STICKY_TEXT_SIZE = 20.sp
internal val STICKY_LINE_HEIGHT = 22.sp

