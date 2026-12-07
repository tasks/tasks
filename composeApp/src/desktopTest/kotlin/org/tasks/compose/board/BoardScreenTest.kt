package org.tasks.compose.board

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.runtime.CompositionLocalProvider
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
            onNodeWithText("bravo").performTouchInput { click(center) }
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
            onNodeWithText("editor").assertExists()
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
            val bounds = onNodeWithText("Board").fetchSemanticsNode().boundsInRoot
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
            val bounds = onNodeWithText("alpha").fetchSemanticsNode().boundsInRoot
            assertTrue("note text too narrow: $bounds", bounds.width > 40f)
        }
    }

    private fun ComposeUiTest.textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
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
            onNodeWithText("(No title)").assertExists()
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
}
