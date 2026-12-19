package org.tasks.compose.board

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.performClick
import org.tasks.xr.LocalSpatialControls
import org.tasks.xr.OrbiterAnchor
import org.tasks.xr.PanelRegistration
import org.tasks.xr.PanelSide
import org.tasks.xr.SidePanel
import org.tasks.xr.SpatialControls
import org.tasks.xr.SpatialDialogOptions
import org.tasks.board.BoardCard
import org.tasks.board.BoardColumn
import org.tasks.board.BoardDrop
import org.tasks.board.BoardViewModel
import org.tasks.board.SubtaskSlot
import org.tasks.data.TaskContainer
import com.todoroo.astrid.core.SortHelper
import org.tasks.data.entity.Task

@OptIn(ExperimentalTestApi::class)
class BoardScreenTest {
    private fun card(id: Long, title: String, status: Int = Task.Status.NEEDS_ACTION, completed: Boolean = false) =
        BoardCard(
            TaskContainer(
                task = Task(
                    id = id,
                    title = title,
                    status = status,
                    completionDate = if (completed) 1L else 0L,
                ),
            ),
            color = 0,
        )

    private val a = card(1, "alpha")
    private val b = card(2, "bravo")
    private val c = card(3, "charlie")
    private val doing = card(4, "doing", status = Task.Status.IN_PROCESS)
    private val done = card(5, "done", completed = true)

    private fun state(canReorder: Boolean) = BoardViewModel.State(
        title = "Board",
        columns = mapOf(
            BoardColumn.TODO to listOf(a, b, c),
            BoardColumn.IN_PROGRESS to listOf(doing),
            BoardColumn.DONE to listOf(done),
        ),
        canReorder = canReorder,
        loading = false,
    )

    private fun drag(
        canReorder: Boolean,
        title: String,
        by: Offset,
        width: Int = 1000,
        touch: Boolean = false,
    ): BoardDrop? {
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = width, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder),
                            onDrop = { result = it },
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            if (touch) {
                onNodeWithText(title, useUnmergedTree = true).performTouchInput {
                    down(center)
                    repeat(20) { moveBy(by / 20f) }
                    up()
                }
            } else {
                onNodeWithText(title, useUnmergedTree = true).performMouseInput {
                    moveTo(center)
                    press()
                    repeat(20) { moveBy(by / 20f) }
                    release()
                }
            }
            waitForIdle()
        }
        return result
    }

    @Test
    fun draggingFromSubtaskToggleMovesCard() {
        val parent = BoardCard(
            TaskContainer(task = Task(id = 70, title = "parent", isCollapsed = true), children = 2),
            color = 0,
            subtaskCount = 2,
        )
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(parent)),
                                loading = false,
                            ),
                            onDrop = { result = it },
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("2", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
                repeat(20) { moveBy(Offset(330f, 0f) / 20f) }
                release()
            }
            waitForIdle()
        }
        assertEquals(parent, result!!.card)
    }

    @Test
    fun hoveringOverDoneMakesRoomAtTheTop() {
        val finished = listOf(done) + (1L..11L).map { card(100 + it, "finished $it", completed = true) }
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = true).let {
                                it.copy(columns = it.columns + (BoardColumn.DONE to finished))
                            },
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            fun top(title: String) = onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
            val before = top("done")
            mainClock.autoAdvance = false
            onNodeWithText("alpha", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
                repeat(20) { moveBy(Offset(650f, 0f) / 20f) }
            }
            mainClock.advanceTimeBy(1_000)
            val during = top("done")
            onRoot().performMouseInput { release() }
            mainClock.advanceTimeBy(1_000)
            mainClock.autoAdvance = true
            assertTrue("done moved from $before to $during", during - before > 100f)
        }
    }

    private fun dragSubtaskWithinStack(canReorderSubtasks: Boolean, by: Float): BoardDrop? {
        val subtasks = (1L..3L).map {
            BoardCard(TaskContainer(task = Task(id = 90 + it, title = "s$it", parent = 90)), 0, level = 1)
        }
        val parent = BoardCard(
            TaskContainer(task = Task(id = 90, title = "parent"), children = 3),
            color = 0,
            subtasks = subtasks,
            subtaskCount = 3,
        )
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            showBoard(
                BoardViewModel.State(
                    title = "Board",
                    columns = mapOf(BoardColumn.TODO to listOf(parent)),
                    loading = false,
                    canReorderSubtasks = canReorderSubtasks,
                ),
                onDrop = { result = it },
            )
            onNodeWithText("s1", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
                repeat(20) { moveBy(Offset(0f, by / 20f)) }
                release()
            }
            waitForIdle()
        }
        return result
    }

    @Test
    fun theSortButtonOpensSorting() {
        var sorts = 0
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                MaterialTheme {
                    BoardScreen(
                        state = state(canReorder = false),
                        onDrop = {},
                        onBack = {},
                        onDismissEditor = {},
                        onSort = { sorts++ },
                        onNewTask = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            onNodeWithContentDescription("Sort").performClick()
            waitForIdle()
        }
        assertEquals(1, sorts)
    }

    @Test
    fun draggingSubtaskWithinItsStackReordersIt() {
        val drop = dragSubtaskWithinStack(canReorderSubtasks = true, by = 96f)!!

        assertEquals(91L, drop.card.id)
        assertEquals(SubtaskSlot(93L), drop.subtaskSlot)
    }

    @Test
    fun draggingSubtaskToTheEndOfItsStack() {
        val drop = dragSubtaskWithinStack(canReorderSubtasks = true, by = 130f)!!

        assertEquals(SubtaskSlot(null), drop.subtaskSlot)
    }

    @Test
    fun subtaskStaysPutWithoutManualSubtaskSort() {
        assertNull(dragSubtaskWithinStack(canReorderSubtasks = false, by = 96f))
    }

    @Test
    fun draggingSubtaskOutUpdatesParentCount() {
        val first = BoardCard(TaskContainer(task = Task(id = 81, title = "first", parent = 80)), 0, level = 1)
        val second = BoardCard(TaskContainer(task = Task(id = 82, title = "second", parent = 80)), 0, level = 1)
        val parent = BoardCard(
            TaskContainer(task = Task(id = 80, title = "parent"), children = 2),
            color = 0,
            subtasks = listOf(first, second),
            subtaskCount = 2,
        )
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(parent)),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("2", useUnmergedTree = true).assertExists()
            mainClock.autoAdvance = false
            onNodeWithText("second", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
                repeat(10) { moveBy(Offset(30f, 0f)) }
            }
            mainClock.advanceTimeByFrame()
            onNodeWithText("2", useUnmergedTree = true).assertDoesNotExist()
            onNodeWithText("1", useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun touchSwipeOnCardDoesNotDrag() {
        assertNull(drag(canReorder = false, title = "alpha", by = Offset(650f, 0f), touch = true))
    }

    @Test
    fun touchLongPressDrags() {
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = { result = it },
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            mainClock.autoAdvance = false
            onNodeWithText("alpha", useUnmergedTree = true).performTouchInput { down(center) }
            mainClock.advanceTimeBy(1000)
            onRoot().performTouchInput {
                repeat(20) { moveBy(Offset(650f, 0f) / 20f) }
                up()
            }
            mainClock.advanceTimeByFrame()
        }
        val drop = result!!
        assertEquals(a, drop.card)
        assertEquals(BoardColumn.DONE, drop.column)
    }

    @Test
    fun touchMovedBeforeLongPressDoesNotPickUpCardUnderFinger() {
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = { result = it },
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val corner = onNodeWithText("alpha", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.bottomRight
            val target = onNodeWithText("doing", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            mainClock.autoAdvance = false
            onRoot().performTouchInput {
                down(corner)
                repeat(5) { moveBy((target - corner) / 5f, delayMillis = 10) }
            }
            mainClock.advanceTimeBy(1000)
            onRoot().performTouchInput {
                repeat(10) { moveBy(Offset(30f, 0f)) }
                up()
            }
            mainClock.advanceTimeByFrame()
        }
        assertNull(result)
    }

    @Test
    fun dragToAnotherColumn() {
        val drop = drag(canReorder = false, title = "alpha", by = Offset(650f, 0f))!!

        assertEquals(a, drop.card)
        assertEquals(BoardColumn.DONE, drop.column)
    }

    @Test
    fun dropIntoDoneGoesOnTopInManualSort() {
        val drop = drag(canReorder = true, title = "charlie", by = Offset(650f, 200f))!!

        assertEquals(BoardColumn.DONE, drop.column)
        assertNull(drop.previous)
        assertEquals(done, drop.next)
    }

    @Test
    fun verticalDragInDoneDoesNothingInManualSort() {
        assertNull(drag(canReorder = true, title = "done", by = Offset(0f, 300f)))
    }

    @Test
    fun dragBelowNeighborInManualSort() {
        val drop = drag(canReorder = true, title = "alpha", by = Offset(0f, 300f))!!

        assertEquals(BoardColumn.TODO, drop.column)
        assertEquals(c, drop.previous)
        assertNull(drop.next)
    }

    @Test
    fun dropBetweenCardsInAnotherColumn() {
        val drop = drag(canReorder = true, title = "charlie", by = Offset(300f, -322f))!!

        assertEquals(BoardColumn.IN_PROGRESS, drop.column)
        assertNull(drop.previous)
        assertEquals(doing, drop.next)
    }

    @Test
    fun verticalDragWithoutManualSortDoesNothing() {
        assertNull(drag(canReorder = false, title = "alpha", by = Offset(0f, 300f)))
    }

    @Test
    fun wideBoardFillsRowsBeforeWrapping() {
        val drop = drag(canReorder = true, title = "alpha", by = Offset(280f, 0f), width = 1800)!!

        assertEquals(BoardColumn.TODO, drop.column)
        assertEquals(b, drop.previous)
        assertEquals(c, drop.next)
    }

    @Test
    fun wideBoardDropsIntoSecondLane() {
        val drop = drag(canReorder = true, title = "charlie", by = Offset(280f, -148f), width = 1800)!!

        assertEquals(BoardColumn.TODO, drop.column)
        assertEquals(a, drop.previous)
        assertEquals(b, drop.next)
    }

    @Test
    fun tapOpensCard() {
        var clicked: BoardCard? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = true),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            onCardClick = { clicked = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("bravo", useUnmergedTree = true).performTouchInput { click(center) }
            waitForIdle()
        }
        assertEquals(b, clicked)
    }

    @Test
    fun showsEditorInDialog() {
        runDesktopComposeUiTest(width = 1400, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            editor = { androidx.compose.material3.Text("editor") },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("editor", useUnmergedTree = true).assertExists()
        }
    }

    private fun many() = (1L..12L).map { card(100 + it, "task $it") }

    @Test
    fun tappingSubtaskLabelToggles() {
        val parent = BoardCard(
            TaskContainer(task = Task(id = 50, title = "parent", isCollapsed = true), children = 2),
            color = 0,
            subtaskCount = 2,
        )
        var toggled: BoardCard? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(parent)),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            onToggleSubtasks = { toggled = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("2", useUnmergedTree = true).performTouchInput { click(center) }
            waitForIdle()
        }
        assertEquals(parent, toggled)
    }

    @Test
    fun subtaskChipTakesTheFourthLine() {
        val title = (1..6).joinToString(" ") { "alpha bravo charlie delta echo foxtrot golf hotel india juliett" }
        val parent = BoardCard(
            TaskContainer(task = Task(id = 50, title = title, isCollapsed = true), children = 2),
            color = 0,
            subtaskCount = 2,
        )
        val plain = BoardCard(TaskContainer(task = Task(id = 51, title = title)), color = 0)
        runDesktopComposeUiTest(width = 1000, height = 900) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(
                                    BoardColumn.TODO to listOf(parent),
                                    BoardColumn.IN_PROGRESS to listOf(plain),
                                ),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val (withChip, without) = onAllNodesWithText(title, useUnmergedTree = true)
                .fetchSemanticsNodes()
                .map { it.boundsInRoot }
                .sortedBy { it.left }
            val chip = onNodeWithText("2", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals(without.width, withChip.width, 3f)
            assertEquals(4f / 3f, without.height / withChip.height, 0.05f)
            assertTrue(chip.top >= withChip.bottom)
        }
    }

    @Test
    fun accessibilityActionTogglesSubtasks() {
        val parent = BoardCard(
            TaskContainer(task = Task(id = 50, title = "parent", isCollapsed = true), children = 2),
            color = 0,
            subtaskCount = 2,
        )
        var toggled: BoardCard? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                MaterialTheme {
                    BoardScreen(
                        state = BoardViewModel.State(
                            title = "Board",
                            columns = mapOf(BoardColumn.TODO to listOf(parent)),
                            loading = false,
                        ),
                        onDrop = {},
                        onBack = {},
                        onDismissEditor = {},
                        onToggleSubtasks = { toggled = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            onNodeWithText("parent").performCustomAccessibilityActionWithLabel("Expand subtasks")
            waitForIdle()
        }
        assertEquals(parent, toggled)
    }

    @Test
    fun keyboardTogglesSubtasksWithoutClickHandler() {
        val parent = BoardCard(
            TaskContainer(task = Task(id = 50, title = "parent", isCollapsed = true), children = 2),
            color = 0,
            subtaskCount = 2,
        )
        var toggled: BoardCard? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                MaterialTheme {
                    BoardScreen(
                        state = BoardViewModel.State(
                            title = "Board",
                            columns = mapOf(BoardColumn.TODO to listOf(parent)),
                            loading = false,
                        ),
                        onDrop = {},
                        onBack = {},
                        onDismissEditor = {},
                        onToggleSubtasks = { toggled = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            onNodeWithText("parent").requestFocus()
            onRoot().performKeyInput { pressKey(Key.Enter) }
            waitForIdle()
        }
        assertEquals(parent, toggled)
    }

    @Test
    fun cardWithoutClickHandlerIsNotClickable() {
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                MaterialTheme {
                    BoardScreen(
                        state = state(canReorder = true),
                        onDrop = {},
                        onBack = {},
                        onDismissEditor = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            onNodeWithText("bravo").assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        }
    }

    @Test
    fun clickingPileEdgeOpensCollapsedCard() {
        val parent = BoardCard(
            TaskContainer(task = Task(id = 49, title = "parent", isCollapsed = true), children = 2),
            color = 0,
            subtaskCount = 2,
        )
        val clicks = mutableListOf<BoardCard>()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(parent)),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            onCardClick = { clicks.add(it) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val bounds = onNodeWithText("parent").fetchSemanticsNode().boundsInRoot
            onRoot().performMouseInput { click(Offset(bounds.right + 7f, bounds.top + 3f)) }
            waitForIdle()
            assertEquals(emptyList<BoardCard>(), clicks)
            onRoot().performMouseInput { click(Offset(bounds.right + 7f, bounds.bottom + 9f)) }
            waitForIdle()
        }
        assertEquals(listOf(parent), clicks)
    }

    @Test
    fun rtlTapNearEdgeOfPiledCardOpensIt() {
        val parent = BoardCard(
            TaskContainer(task = Task(id = 49, title = "parent", isCollapsed = true), children = 2),
            color = 0,
            subtaskCount = 2,
        )
        val clicks = mutableListOf<BoardCard>()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(parent)),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            onCardClick = { clicks.add(it) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val bounds = onNodeWithText("parent").fetchSemanticsNode().boundsInRoot
            onRoot().performMouseInput { click(Offset(bounds.right - 5f, bounds.center.y)) }
            waitForIdle()
            onRoot().performMouseInput { click(Offset(bounds.left - 7f, bounds.bottom + 9f)) }
            waitForIdle()
        }
        assertEquals(listOf(parent, parent), clicks)
    }

    @Test
    fun shallowerSubtaskBesideDeeperOneOpens() {
        fun sub(id: Long, title: String, level: Int, parent: Long, children: Int = 0) = BoardCard(
            TaskContainer(task = Task(id = id, title = title, parent = parent), children = children),
            color = 0,
            level = level,
            subtaskCount = children,
        )
        val parent = BoardCard(
            TaskContainer(task = Task(id = 80, title = "root"), children = 2),
            color = 0,
            subtasks = listOf(
                sub(81, "a", level = 1, parent = 80, children = 1),
                sub(82, "a1", level = 2, parent = 81),
                sub(83, "b", level = 1, parent = 80),
            ),
            subtaskCount = 2,
        )
        val clicks = mutableListOf<BoardCard>()
        runDesktopComposeUiTest(width = 1000, height = 900) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(parent)),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            onCardClick = { clicks.add(it) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val text = onNodeWithText("b", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            onRoot().performTouchInput { click(Offset(text.left - 6f, text.bottom - 60f)) }
            waitForIdle()
        }
        assertEquals("b", clicks.single().task.title)
    }

    @Test
    fun draggingSubtaskCarriesItsSubtasks() {
        val child = BoardCard(TaskContainer(task = Task(id = 61, title = "child", parent = 60), children = 1), 0, level = 1, subtaskCount = 1)
        val grandchild = BoardCard(TaskContainer(task = Task(id = 62, title = "grandchild", parent = 61)), 0, level = 2)
        val parent = BoardCard(
            TaskContainer(task = Task(id = 60, title = "parent"), children = 2),
            color = 0,
            subtasks = listOf(child, grandchild),
            subtaskCount = 2,
        )
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(parent)),
                                loading = false,
                            ),
                            onDrop = { result = it },
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("child", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
                repeat(20) { moveBy(Offset(330f, 0f) / 20f) }
                release()
            }
            waitForIdle()
        }
        val drop = result!!
        assertEquals(child, drop.card)
        assertEquals(BoardColumn.IN_PROGRESS, drop.column)
        assertEquals(listOf(grandchild), drop.carried)
    }

    @Test
    fun pickingListClosesPicker() {
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            startPanel = { closePanel ->
                                androidx.compose.material3.TextButton(onClick = closePanel) {
                                    androidx.compose.material3.Text("pick me")
                                }
                            },
                            onNewTask = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("pick me", useUnmergedTree = true).assertDoesNotExist()
            onNodeWithText("Board", useUnmergedTree = true).performTouchInput { click(center) }
            waitForIdle()
            onNodeWithText("pick me", useUnmergedTree = true).assertDoesNotExist()
            onNodeWithContentDescription("Navigation drawer").performClick()
            waitForIdle()
            onNodeWithText("pick me", useUnmergedTree = true).performTouchInput { click(center) }
            waitForIdle()
            onNodeWithText("pick me", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun theToolbarSitsInTheBottomCenterOfTheBoard() {
        var newTasks = 0
        var sorts = 0
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { NewTaskBoard(onNewTask = { newTasks++ }, onSort = { sorts++ }) }
            val fab = onNodeWithContentDescription("New task").getBoundsInRoot()
            val sort = onNodeWithContentDescription("Sort").getBoundsInRoot()
            assertEquals(500f, ((sort.left + fab.right) / 2).value, 12f)
            assertTrue(fab.bottom.value in 670f..684f)
            onNodeWithContentDescription("New task").performClick()
            onNodeWithContentDescription("Sort").performClick()
            waitForIdle()
        }
        assertEquals(1, newTasks)
        assertEquals(1, sorts)
    }

    @Test
    fun theLastToDoNoteScrollsClearOfTheToolbar() {
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { NewTaskBoard(onNewTask = {}) }
            onNodeWithContentDescription("To do").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5000f) }
            waitForIdle()
            val last = onNodeWithText("task 12", useUnmergedTree = true).getBoundsInRoot()
            assertTrue(last.bottom.value <= 700f - 16f - 64f)
        }
    }

    @Test
    fun theBoardHasNoSeparateSortButtonOutsideTheToolbar() {
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { NewTaskBoard(onNewTask = {}, onSort = {}) }
            onAllNodesWithContentDescription("Sort").assertCountEquals(1)
        }
    }

    @Composable
    private fun NewTaskBoard(onNewTask: () -> Unit, onSort: (() -> Unit)? = null) {
        CompositionLocalProvider(LocalDensity provides Density(1f)) {
            MaterialTheme {
                BoardScreen(
                    state = BoardViewModel.State(title = "Board", key = "one", columns = mapOf(BoardColumn.TODO to many()), loading = false),
                    onDrop = {},
                    onBack = {},
                    onDismissEditor = {},
                    onNewTask = onNewTask,
                    onSort = onSort,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    @Test
    fun switchingListsResetsScroll() {
        var state by mutableStateOf(
            BoardViewModel.State(title = "Board", key = "one", columns = mapOf(BoardColumn.TODO to many()), loading = false)
        )
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(state = state, onDrop = {}, onBack = {}, onDismissEditor = {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            onNodeWithContentDescription("To do").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5000f) }
            waitForIdle()
            onNodeWithText("task 12", useUnmergedTree = true).assertExists()
            state = state.copy(key = "two", title = "Other")
            waitForIdle()
            onNodeWithText("task 12", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Test
    fun gesturesWorkAfterSwitchingLists() {
        var state by mutableStateOf(
            BoardViewModel.State(title = "Board", key = "one", columns = mapOf(BoardColumn.TODO to many()), loading = false)
        )
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(state = state, onDrop = {}, onBack = {}, onDismissEditor = {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            state = state.copy(key = "two", title = "Other")
            waitForIdle()
            onNodeWithText("task 1", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                scroll(10f)
            }
            waitForIdle()
            assertTrue(columnScroll("To do") > 0f)
        }
    }

    @Test
    fun titleVisibleInNarrowWindow() {
        runDesktopComposeUiTest(width = 380, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(title = "Board", columns = emptyMap(), loading = false),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val bounds = onNodeWithText("Board", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("title has no width: $bounds", bounds.width > 0f)
        }
    }

    @Test
    fun puttingCardBackAtBottomOfScrolledColumnDoesNotReorder() {
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to many()),
                                canReorder = true,
                                loading = false,
                            ),
                            onDrop = { result = it },
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val spot = onNodeWithText("task 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            onRoot().performMouseInput {
                moveTo(spot)
                scroll(100f)
            }
            waitForIdle()
            onNodeWithText("task 11", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
                repeat(20) { moveBy(Offset(0f, 1.5f)) }
                release()
            }
            waitForIdle()
        }
        assertNull(result)
    }

    @Test
    fun deeplyNestedSubtaskStaysTappable() {
        val depth = 8
        val parent = BoardCard(
            TaskContainer(task = Task(id = 70, title = "root"), children = 1),
            color = 0,
            subtasks = (1..depth).map { level ->
                BoardCard(
                    TaskContainer(task = Task(id = 70L + level, title = "d$level", parent = 70L + level - 1)),
                    color = 0,
                    level = level,
                    subtaskCount = if (level < depth) 1 else 0,
                )
            },
            subtaskCount = depth,
        )
        val clicks = mutableListOf<BoardCard>()
        runDesktopComposeUiTest(width = 360, height = 900) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(parent)),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            onCardClick = { clicks.add(it) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val bounds = onNodeWithText("d$depth", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("deepest subtask collapsed: $bounds", bounds.width > 0f)
            onRoot().performTouchInput { click(bounds.center) }
            waitForIdle()
        }
        assertEquals("d$depth", clicks.single().task.title)
    }

    @Test
    fun refreshDuringDragDoesNotReorderInPlace() {
        var state by mutableStateOf(state(canReorder = true))
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(state = state, onDrop = { result = it }, onBack = {}, onDismissEditor = {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            val row = onNodeWithText("charlie", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top -
                onNodeWithText("bravo", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
            mainClock.autoAdvance = false
            onNodeWithText("charlie", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
                repeat(10) { moveBy(Offset(0f, 4f)) }
            }
            mainClock.advanceTimeByFrame()
            state = state.copy(
                columns = state.columns + (BoardColumn.TODO to listOf(card(6, "new"), a, b, c))
            )
            mainClock.advanceTimeByFrame()
            onRoot().performMouseInput {
                repeat(10) { moveBy(Offset(0f, (row - 40f) / 10f)) }
                release()
            }
            mainClock.advanceTimeByFrame()
        }
        assertNull(result)
    }

    @Test
    fun narrowWindowKeepsNotesReadable() {
        runDesktopComposeUiTest(width = 360, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(state = state(canReorder = false), onDrop = {}, onBack = {}, onDismissEditor = {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            val bounds = onNodeWithText("alpha", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("note text too narrow: $bounds", bounds.width > 40f)
        }
    }

    private fun ComposeUiTest.textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.single()
    }

    @Test
    fun blankTitleShowsPlaceholder() {
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(card(1, " "))),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("(No title)", useUnmergedTree = true).assertExists()
        }
    }

    @Test
    fun largeFontScaleTruncatesNoteByLines() {
        val title = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen"
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to listOf(card(1, title))),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val layout = textLayout(title)
            assertEquals("lines cut by height instead of maxLines", layout.layoutInput.maxLines, layout.lineCount)
        }
    }

    @Test
    fun mouseHoldBeforeDragMovesCard() {
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(state = state(canReorder = false), onDrop = { result = it }, onBack = {}, onDismissEditor = {}, modifier = Modifier.fillMaxSize())
                    }
                }
            }
            mainClock.autoAdvance = false
            onNodeWithText("alpha", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
            }
            mainClock.advanceTimeBy(1000)
            onRoot().performMouseInput {
                repeat(20) { moveBy(Offset(650f, 0f) / 20f) }
                release()
            }
            mainClock.advanceTimeByFrame()
        }
        assertEquals(BoardColumn.DONE, result!!.column)
    }

    @Test
    fun touchHoldBesideCardsThenSwipeScrolls() {
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(BoardColumn.TODO to many()),
                                loading = false,
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            val before = onNodeWithText("task 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val spot = Offset(30f, before.center.y + 200f)
            mainClock.autoAdvance = false
            onRoot().performTouchInput { down(spot) }
            mainClock.advanceTimeBy(1000)
            onRoot().performTouchInput {
                repeat(20) { moveBy(Offset(0f, -300f) / 20f) }
                up()
            }
            mainClock.advanceTimeByFrame()
            val after = onAllNodesWithText("task 1", useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
            assertTrue("column did not scroll: $after", after == null || after.top < before.top - 100f)
        }
    }

    @Test
    fun touchHoldAndReleaseDoesNotOpenCard() {
        val clicks = mutableListOf<BoardCard>()
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = { result = it },
                            onBack = {},
                            onDismissEditor = {},
                            onCardClick = { clicks.add(it) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            mainClock.autoAdvance = false
            onNodeWithText("alpha", useUnmergedTree = true).performTouchInput { down(center) }
            mainClock.advanceTimeBy(1000)
            onRoot().performTouchInput { up() }
            mainClock.advanceTimeBy(1000)
        }
        assertTrue("opened $clicks", clicks.isEmpty())
        assertNull(result)
    }
    private class FakeSpatialControls : SpatialControls {
        override var isFullSpace by mutableStateOf(false)
        override fun requestFullSpace() { isFullSpace = true }
        override fun requestHomeSpace() { isFullSpace = false }
        override fun holdFullSpace() = PanelRegistration {}
        override fun showSidePanel(side: PanelSide, panel: SidePanel) = PanelRegistration {}

        @Composable
        override fun Orbiter(anchor: OrbiterAnchor, content: @Composable () -> Unit) = content()

        @Composable
        override fun Dialog(onDismiss: () -> Unit, options: SpatialDialogOptions, content: @Composable () -> Unit) =
            content()
    }

    private class PanelHostingSpatialControls : SpatialControls {
        override var isFullSpace by mutableStateOf(true)
        private val panels = mutableStateListOf<SidePanel>()
        override fun requestFullSpace() { isFullSpace = true }
        override fun requestHomeSpace() { isFullSpace = false }
        override fun holdFullSpace() = PanelRegistration {}
        override fun showSidePanel(side: PanelSide, panel: SidePanel): PanelRegistration {
            panels.add(panel)
            return PanelRegistration { panels.remove(panel) }
        }

        @Composable
        fun Panels() {
            panels.toList().forEach { key(it) { it.content() } }
        }

        @Composable
        override fun Orbiter(anchor: OrbiterAnchor, content: @Composable () -> Unit) = content()

        @Composable
        override fun Dialog(onDismiss: () -> Unit, options: SpatialDialogOptions, content: @Composable () -> Unit) =
            content()
    }

    @Test
    fun switchingSpacesWithAnEditorOpenKeepsOneEditor() {
        val spatial = PanelHostingSpatialControls()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                val states = rememberSaveableStateHolder()
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalSpatialControls provides spatial) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            editor = { states.SaveableStateProvider("editor") { Text("editor") } },
                            modifier = Modifier.fillMaxSize(),
                        )
                        spatial.Panels()
                    }
                }
            }
            onAllNodesWithText("editor", useUnmergedTree = true).assertCountEquals(1)
            spatial.requestHomeSpace()
            waitForIdle()
            onAllNodesWithText("editor", useUnmergedTree = true).assertCountEquals(1)
            spatial.requestFullSpace()
            waitForIdle()
            onAllNodesWithText("editor", useUnmergedTree = true).assertCountEquals(1)
        }
    }

    private fun fullSpaceEditorTaps(tap: androidx.compose.ui.test.ComposeUiTest.() -> Unit): Pair<Int, List<BoardCard>> {
        val spatial = FakeSpatialControls().apply { requestFullSpace() }
        var dismissed = 0
        val clicked = mutableListOf<BoardCard>()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalSpatialControls provides spatial) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = {},
                            onBack = {},
                            onCardClick = { clicked += it },
                            onDismissEditor = { dismissed++ },
                            editor = { Text("editor") },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            waitForIdle()
            tap()
            waitForIdle()
        }
        return dismissed to clicked
    }

    @Test
    fun tappingBoardInFullSpaceDismissesEditor() {
        val (dismissed, clicked) = fullSpaceEditorTaps {
            onRoot().performTouchInput { click(Offset(width / 2f, height - 10f)) }
        }
        assertEquals(1, dismissed)
        assertTrue(clicked.isEmpty())
    }

    @Test
    fun tappingCardInFullSpaceOpensItWithoutDismissing() {
        val (dismissed, clicked) = fullSpaceEditorTaps {
            onNodeWithText("bravo", useUnmergedTree = true).performTouchInput { click(center) }
        }
        assertEquals(0, dismissed)
        assertEquals(listOf(b), clicked)
    }

    @Test
    fun draggingBoardInFullSpaceKeepsEditor() {
        val (dismissed, _) = fullSpaceEditorTaps {
            onRoot().performTouchInput { swipe(Offset(width / 2f, height - 10f), Offset(width / 2f - 200f, height - 10f)) }
        }
        assertEquals(0, dismissed)
    }

    @Test
    fun fullSpaceUsesTheBoardToolbarAndCornerActions() {
        val spatial = PanelHostingSpatialControls()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalSpatialControls provides spatial) {
                    MaterialTheme {
                        spatial.Panels()
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            startPanel = { Text("picker") },
                            onNewTask = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("Board").assertIsDisplayed()
            onNodeWithContentDescription("New task").assertIsDisplayed()
            onNodeWithContentDescription("Switch to Home Space").assertIsDisplayed()
            onNodeWithContentDescription("Switch to Full Space").assertDoesNotExist()
            onNodeWithText("picker", useUnmergedTree = true).assertExists()
            onNodeWithContentDescription("Navigation drawer").performClick()
            waitForIdle()
            onNodeWithText("picker", useUnmergedTree = true).assertDoesNotExist()
            onNodeWithContentDescription("Navigation drawer").performClick()
            waitForIdle()
            onNodeWithText("picker", useUnmergedTree = true).assertExists()
            onNodeWithContentDescription("Switch to Home Space").performClick()
            waitForIdle()
            onNodeWithContentDescription("Switch to Full Space").assertIsDisplayed()
        }
    }

    @Test
    fun pickerStaysClosedAfterFullSpaceRoundTrip() {
        val spatial = FakeSpatialControls()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f), LocalSpatialControls provides spatial) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = false),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            startPanel = { Text("picker") },
                            onNewTask = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithContentDescription("Navigation drawer").performClick()
            waitForIdle()
            onNodeWithText("picker", useUnmergedTree = true).assertExists()
            spatial.requestFullSpace()
            waitForIdle()
            spatial.requestHomeSpace()
            waitForIdle()
            onNodeWithText("picker", useUnmergedTree = true).assertDoesNotExist()
        }
    }

    @Composable
    private fun ManyBoard(
        onCardClick: (BoardCard) -> Unit = {},
        onDrop: (BoardDrop) -> Unit = {},
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    ) {
        CompositionLocalProvider(LocalDensity provides Density(1f), LocalLayoutDirection provides layoutDirection) {
            MaterialTheme {
                BoardScreen(
                    state = BoardViewModel.State(
                        title = "Board",
                        columns = mapOf(BoardColumn.TODO to many()),
                        loading = false,
                    ),
                    onDrop = onDrop,
                    onBack = {},
                    onDismissEditor = {},
                    onCardClick = onCardClick,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    private fun ComposeUiTest.columnScroll(label: String) =
        onNodeWithContentDescription(label).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].value()

    @Test
    fun keyboardMovesBetweenNotesAndOpensThem() {
        val clicks = mutableListOf<BoardCard>()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { ManyBoard(onCardClick = { clicks.add(it) }) }
            onNodeWithText("task 12", useUnmergedTree = true).assertDoesNotExist()
            onNodeWithText("task 1").requestFocus()
            repeat(11) {
                onRoot().performKeyInput { pressKey(Key.Tab) }
                waitForIdle()
            }
            onNodeWithText("task 12").assertIsFocused()
            assertTrue(columnScroll("To do") > 0f)
            onRoot().performKeyInput { pressKey(Key.Enter) }
            waitForIdle()
        }
        assertEquals(listOf("task 12"), clicks.map { it.task.title })
    }

    @Test
    fun horizontalSwipeOnCardIsNotATap() {
        val clicks = mutableListOf<BoardCard>()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { ManyBoard(onCardClick = { clicks.add(it) }) }
            onNodeWithText("task 1", useUnmergedTree = true).performTouchInput {
                down(center)
                repeat(10) { moveBy(Offset(10f, 0f)) }
                up()
            }
            waitForIdle()
        }
        assertTrue(clicks.isEmpty())
    }

    @Test
    fun shortWindowDoesNotSquashNotes() {
        fun noteHeight(height: Int): Int {
            var result = 0
            runDesktopComposeUiTest(width = 1000, height = height) {
                setContent { ManyBoard() }
                result = onNodeWithText("task 1", useUnmergedTree = true).fetchSemanticsNode().size.height
            }
            return result
        }
        val tall = noteHeight(700)
        val short = noteHeight(200)
        assertTrue("squashed: $short < $tall", short == tall)
    }

    @Test
    fun wheelOverHeaderDoesNotScrollColumn() {
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { ManyBoard() }
            onRoot().performMouseInput {
                moveTo(Offset(30f, 20f))
                scroll(5f)
            }
            waitForIdle()
            assertTrue(columnScroll("To do") == 0f)
            onRoot().performMouseInput {
                moveTo(Offset(30f, 500f))
                scroll(5f)
            }
            waitForIdle()
            assertTrue(columnScroll("To do") > 0f)
        }
    }

    @Test
    fun rtlGesturesUseTheColumnUnderThePointer() {
        val clicks = mutableListOf<BoardCard>()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { ManyBoard(onCardClick = { clicks.add(it) }, layoutDirection = LayoutDirection.Rtl) }
            val spot = onNodeWithText("task 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            assertTrue("To do not mirrored: $spot", spot.x > 500f)
            onRoot().performTouchInput { click(spot) }
            waitForIdle()
            onRoot().performTouchInput {
                down(Offset(970f, 500f))
                repeat(5) { moveBy(Offset(0f, -40f)) }
                up()
            }
            waitForIdle()
            assertTrue(columnScroll("To do") > 0f)
        }
        assertEquals("task 1", clicks.single().task.title)
    }

    @Test
    fun secondaryMouseButtonDoesNotScrollOrOpen() {
        val clicks = mutableListOf<BoardCard>()
        val drops = mutableListOf<BoardDrop>()
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { ManyBoard(onCardClick = { clicks.add(it) }, onDrop = { drops.add(it) }) }
            val spot = onNodeWithText("task 1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
            onRoot().performMouseInput {
                moveTo(spot)
                press(MouseButton.Secondary)
                repeat(10) { moveBy(Offset(40f, -20f)) }
                release(MouseButton.Secondary)
                moveTo(spot)
                rightClick(spot)
            }
            waitForIdle()
            assertEquals(0f, columnScroll("To do"))
        }
        assertTrue("opened $clicks", clicks.isEmpty())
        assertTrue("dropped $drops", drops.isEmpty())
    }

    @Test
    fun expandingSubtasksKeepsReadingOrder() {
        val subtasks = (1L..3L).map {
            BoardCard(TaskContainer(task = Task(id = 90 + it, title = "sub $it", parent = 80)), 0, level = 1)
        }
        val collapsed = BoardCard(
            TaskContainer(task = Task(id = 80, title = "A", isCollapsed = true), children = 3),
            color = 0,
            subtaskCount = 3,
        )
        val expanded = BoardCard(
            TaskContainer(task = Task(id = 80, title = "A"), children = 3),
            color = 0,
            subtasks = subtasks,
            subtaskCount = 3,
        )
        val others = listOf("B", "C", "D").mapIndexed { i, title -> card(81L + i, title) }
        var parent by mutableStateOf(collapsed)
        runDesktopComposeUiTest(width = 1800, height = 900) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(title = "Board", columns = mapOf(BoardColumn.TODO to listOf(parent) + others), loading = false),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            fun top(title: String) = onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
            fun left(title: String) = onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
            assertTrue("expected two lanes", left("B") > left("A") + 100f)
            assertEquals(left("A"), left("C"), 1f)
            parent = expanded
            waitForIdle()
            onNodeWithText("sub 3", useUnmergedTree = true).assertExists()
            assertEquals(left("B"), left("C"), 1f)
            assertTrue("B ${top("B")} C ${top("C")} D ${top("D")}", top("B") <= top("C") && top("C") <= top("D"))
        }
    }

    @Test
    fun sortGroupHeadersSpanTheColumn() {
        runDesktopComposeUiTest(width = 2000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(
                                    BoardColumn.TODO to listOf(
                                        grouped(81, "first", 0),
                                        grouped(82, "second", 0),
                                        grouped(83, "third", 1),
                                    ),
                                ),
                                loading = false,
                                groupMode = SortHelper.SORT_IMPORTANCE,
                                headers = mapOf(0L to "High priority", 1L to "Medium priority"),
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            listOf("High priority", "Medium priority").forEach { title ->
                val header = onNodeWithText(title)
                header.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
                val width = header.fetchSemanticsNode().boundsInRoot.width
                assertTrue("$title is $width wide", width > 2 * 280f)
            }
        }
    }

    @Test
    fun longSortGroupHeaderShrinksInsteadOfTruncating() {
        val wrapped = "A longer sort group header that wraps"
        val long = "A very long sort group header that would not fit on two lines at the full size"
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = BoardViewModel.State(
                                title = "Board",
                                columns = mapOf(
                                    BoardColumn.TODO to listOf(
                                        grouped(81, "first", 0),
                                        grouped(82, "second", 1),
                                        grouped(83, "third", 2),
                                    ),
                                ),
                                loading = false,
                                groupMode = SortHelper.SORT_IMPORTANCE,
                                headers = mapOf(0L to long, 1L to "Short", 2L to wrapped),
                            ),
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            fun layout(text: String): TextLayoutResult {
                val results = mutableListOf<TextLayoutResult>()
                onNodeWithText(text, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                return results.single()
            }
            fun TextLayoutResult.lineHeight() = getLineBottom(0) - getLineTop(0)
            val short = layout("Short")
            val two = layout(wrapped)
            val shrunk = layout(long)
            assertEquals(2, two.lineCount)
            assertEquals(short.lineHeight(), two.lineHeight(), 0.5f)
            assertEquals(2, shrunk.lineCount)
            assertFalse(shrunk.isLineEllipsized(1))
            assertTrue(shrunk.lineHeight() < short.lineHeight())
        }
    }

    @Test
    fun tappingSortGroupHeaderTogglesItsCards() {
        var state by mutableStateOf(
            BoardViewModel.State(
                title = "Board",
                columns = mapOf(
                    BoardColumn.TODO to listOf(grouped(91, "urgent", 0), grouped(92, "someday", 3)),
                ),
                loading = false,
                groupMode = SortHelper.SORT_IMPORTANCE,
                headers = mapOf(0L to "High priority", 3L to "No priority"),
            )
        )
        var toggled: Pair<BoardColumn, Long>? = null
        runDesktopComposeUiTest(width = 2000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state,
                            onDrop = {},
                            onBack = {},
                            onDismissEditor = {},
                            onToggleGroup = { column, header ->
                                toggled = column to header
                                val group = column to header
                                state = state.copy(
                                    collapsed = if (group in state.collapsed) state.collapsed - group else state.collapsed + group
                                )
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            onNodeWithText("High priority").performClick()
            waitForIdle()
            assertEquals(BoardColumn.TODO to 0L, toggled)
            onAllNodesWithText("urgent", useUnmergedTree = true).assertCountEquals(0)
            onNodeWithText("someday", useUnmergedTree = true).assertExists()
            onNodeWithText("+1", useUnmergedTree = true).assertExists()
            onNodeWithText("High priority").performClick()
            waitForIdle()
            onNodeWithText("urgent", useUnmergedTree = true).assertExists()
            onAllNodesWithText("+1", useUnmergedTree = true).assertCountEquals(0)
        }
    }

    private fun grouped(
        id: Long,
        title: String,
        priority: Long,
        status: Int = Task.Status.NEEDS_ACTION,
        subtaskCount: Int = 0,
    ) = BoardCard(
        TaskContainer(task = Task(id = id, title = title, status = status), sortGroup = priority),
        color = 0,
        subtaskCount = subtaskCount,
    )

    private fun groupedState(
        columns: Map<BoardColumn, List<BoardCard>>,
        collapsed: Set<Pair<BoardColumn, Long>> = emptySet(),
    ) = BoardViewModel.State(
        title = "Board",
        columns = columns,
        loading = false,
        groupMode = SortHelper.SORT_IMPORTANCE,
        headers = mapOf(0L to "High priority", 1L to "Medium priority"),
        collapsed = collapsed,
    )

    private fun ComposeUiTest.showBoard(state: BoardViewModel.State, onDrop: (BoardDrop) -> Unit = {}) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    BoardScreen(
                        state = state,
                        onDrop = onDrop,
                        onBack = {},
                        onDismissEditor = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    @Test
    fun loneCardUnderHeaderScrollsToLastSubtask() = runDesktopComposeUiTest(width = 1800, height = 700) {
        val parent = BoardCard(
            TaskContainer(task = Task(id = 200, title = "parent", status = Task.Status.IN_PROCESS), sortGroup = 0, children = 40),
            color = 0,
            subtasks = (1..40).map { i ->
                BoardCard(
                    TaskContainer(task = Task(id = 200L + i, title = "sub $i", parent = 200, status = Task.Status.IN_PROCESS)),
                    color = 0,
                    level = 1,
                )
            },
            subtaskCount = 40,
        )
        showBoard(groupedState(mapOf(BoardColumn.IN_PROGRESS to listOf(parent))))
        val spot = onNodeWithText("parent", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        repeat(30) {
            onRoot().performMouseInput {
                moveTo(spot)
                scroll(10f)
            }
            waitForIdle()
        }
        val last = onNodeWithText("sub 40", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("last subtask not scrolled into view: $last", last.bottom in 0f..700f)
    }

    @Test
    fun scatteredSortGroupShowsOneHeader() = runDesktopComposeUiTest(width = 2000, height = 700) {
        showBoard(
            groupedState(
                mapOf(BoardColumn.TODO to listOf(grouped(101, "a", 0), grouped(102, "b", 1), grouped(103, "c", 0)))
            )
        )
        onAllNodesWithText("High priority").assertCountEquals(1)
        onAllNodesWithText("Medium priority").assertCountEquals(1)
    }

    @Test
    fun collapsedCountIncludesFoldedSubtasks() = runDesktopComposeUiTest(width = 2000, height = 700) {
        showBoard(
            groupedState(
                columns = mapOf(BoardColumn.TODO to listOf(grouped(111, "parent", 0, subtaskCount = 3))),
                collapsed = setOf(BoardColumn.TODO to 0L),
            )
        )
        onNodeWithText("+4", useUnmergedTree = true).assertExists()
        onNodeWithContentDescription("4 tasks", useUnmergedTree = true).assertExists()
    }

    @Test
    fun draggedCardStaysVisibleInCollapsedGroup() {
        var result: BoardDrop? = null
        runDesktopComposeUiTest(width = 1500, height = 700) {
            showBoard(
                state = groupedState(
                    columns = mapOf(
                        BoardColumn.TODO to listOf(grouped(121, "mover", 0)),
                        BoardColumn.IN_PROGRESS to listOf(grouped(122, "resting", 0, status = Task.Status.IN_PROCESS)),
                    ),
                    collapsed = setOf(BoardColumn.IN_PROGRESS to 0L),
                ),
                onDrop = { result = it },
            )
            onNodeWithText("+1", useUnmergedTree = true).assertExists()
            mainClock.autoAdvance = false
            onNodeWithText("mover", useUnmergedTree = true).performMouseInput {
                moveTo(center)
                press()
                repeat(20) { moveBy(Offset(500f, 0f) / 20f) }
            }
            mainClock.advanceTimeBy(1_000)
            onNodeWithText("+1", useUnmergedTree = true).assertExists()
            onAllNodesWithText("+2", useUnmergedTree = true).assertCountEquals(0)
            onRoot().performMouseInput { release() }
            mainClock.autoAdvance = true
            waitForIdle()
        }
        assertEquals(BoardColumn.IN_PROGRESS, result?.column)
    }
}
