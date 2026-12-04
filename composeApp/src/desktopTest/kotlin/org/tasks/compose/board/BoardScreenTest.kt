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
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.board.BoardCard
import org.tasks.board.BoardColumn
import org.tasks.board.BoardViewModel
import org.tasks.data.TaskContainer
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

    @Test
    fun tapOpensCard() {
        var clicked: BoardCard? = null
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(
                            state = state(canReorder = true),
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
    fun switchingListsResetsScroll() {
        var state by mutableStateOf(
            BoardViewModel.State(title = "Board", key = "one", columns = mapOf(BoardColumn.TODO to many()), loading = false)
        )
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(state = state, onBack = {}, onDismissEditor = {}, modifier = Modifier.fillMaxSize())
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
                        BoardScreen(state = state, onBack = {}, onDismissEditor = {}, modifier = Modifier.fillMaxSize())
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
    fun narrowWindowKeepsNotesReadable() {
        runDesktopComposeUiTest(width = 360, height = 700) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialTheme {
                        BoardScreen(state = state(canReorder = false), onBack = {}, onDismissEditor = {}, modifier = Modifier.fillMaxSize())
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

    @Composable
    private fun ManyBoard(
        onCardClick: (BoardCard) -> Unit = {},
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
        runDesktopComposeUiTest(width = 1000, height = 700) {
            setContent { ManyBoard(onCardClick = { clicks.add(it) }) }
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
    }
}
