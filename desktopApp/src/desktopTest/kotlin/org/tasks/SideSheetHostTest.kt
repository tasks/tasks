package org.tasks

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3AdaptiveApi::class)
class SideSheetHostTest {

    private data object ListKey : NavKey
    private data class SheetKey(val id: String) : NavKey

    private val backStack = mutableStateListOf<NavKey>(ListKey)
    private var enabled by mutableStateOf(true)
    private var ready by mutableStateOf(true)
    private var listTaps = 0
    private val host = SideSheetHostState(revealed = false)
    private var dismissals = 0
    private var sheetTaps = 0
    private val fieldFocus = FocusRequester()

    private fun ComposeUiTest.showSheets() {
        setContent {
            val strategy = remember(enabled) {
                SideSheetSceneStrategy(enabled = enabled, host = host, expected = { backStack.last() is SheetKey })
            }
            val listDetail = rememberListDetailSceneStrategy<NavKey>(directive = TWO_PANE)
            val instant = EnterTransition.None togetherWith ExitTransition.None
            Box(Modifier.fillMaxSize()) {
                NavDisplay(
                    backStack = backStack,
                    onBack = { backStack.removeAt(backStack.lastIndex) },
                    sceneStrategies = listOf(strategy, listDetail),
                    transitionSpec = { instant },
                    popTransitionSpec = { instant },
                    predictivePopTransitionSpec = { instant },
                    entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                    entryProvider = entryProvider {
                        entry<ListKey>(metadata = ListDetailSceneStrategy.listPane()) {
                            Box(Modifier.fillMaxSize().clickable { listTaps++ }) { Text(LIST) }
                        }
                        entry<SheetKey>(metadata = ListDetailSceneStrategy.detailPane() + sideSheet()) {
                            Column {
                                Text("sheet ${it.id}", Modifier.clickable { sheetTaps++ })
                                BasicTextField(
                                    value = "",
                                    onValueChange = {},
                                    modifier = Modifier.testTag(FIELD).focusRequester(fieldFocus),
                                )
                            }
                        }
                    },
                )
                SideSheetHost(
                    state = host,
                    width = 300.dp,
                    enabled = enabled,
                    expected = backStack.last() is SheetKey,
                    ready = { ready },
                    onDismiss = {
                        dismissals++
                        backStack.removeAt(backStack.lastIndex)
                    },
                )
            }
        }
    }

    @Test
    fun aTapBeforeTheEditorIsReadyReachesTheList() = runComposeUiTest {
        ready = false
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()

        onNodeWithText(LIST).performClick()
        waitForIdle()

        assertEquals(1, listTaps)
        assertEquals(0, dismissals)
        assertEquals(SheetKey("a"), backStack.last())
    }

    @Test
    fun aTapOnTheScrimClosesAReadyEditor() = runComposeUiTest {
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()

        onNodeWithText(LIST).performClick()
        waitForIdle()

        assertEquals(0, listTaps)
        assertEquals(1, dismissals)
    }

    @Test
    fun aTapWhileTheNextEditorLoadsGoesNowhere() = runComposeUiTest {
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()

        runOnIdle {
            ready = false
            backStack[backStack.lastIndex] = SheetKey("b")
        }
        waitForIdle()
        onNodeWithText(LIST).performClick()
        waitForIdle()

        assertEquals(0, listTaps)
        assertEquals(0, dismissals)
        assertEquals(SheetKey("b"), backStack.last())
    }

    @Test
    fun returningToTheSheetLayoutShowsAnOpenEditorWithoutAnimating() = runComposeUiTest {
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()

        runOnIdle { enabled = false }
        waitForIdle()
        mainClock.autoAdvance = false
        enabled = true
        mainClock.advanceTimeByFrame()

        assertEquals(1f, host.reveal.value)
    }

    @Test
    fun enteringTheSheetLayoutShowsTheEditorOnce() = runComposeUiTest {
        enabled = false
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()

        mainClock.autoAdvance = false
        enabled = true
        val counts = List(20) {
            mainClock.advanceTimeByFrame()
            onAllNodesWithText("sheet a").fetchSemanticsNodes().size
        }

        assertEquals(1, counts.max())
        assertEquals(1, counts.last())
    }

    @Test
    fun leavingTheSheetLayoutShowsTheEditorOnce() = runComposeUiTest {
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()

        mainClock.autoAdvance = false
        enabled = false
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeByFrame()

        assertEquals(1, onAllNodesWithText("sheet a").fetchSemanticsNodes().size)
    }

    @Test
    fun reopeningDuringTheSlideOutShowsTheEditor() = runComposeUiTest {
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()

        mainClock.autoAdvance = false
        backStack.removeAt(backStack.lastIndex)
        repeat(5) { mainClock.advanceTimeByFrame() }
        backStack.add(SheetKey("a"))
        repeat(60) { mainClock.advanceTimeByFrame() }

        assertEquals(1f, host.reveal.value)
        assertEquals(1, onAllNodesWithText("sheet a").fetchSemanticsNodes().size)
    }

    @Test
    fun aClosedEditorIgnoresTapsWhileItSlidesOut() = runComposeUiTest {
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()

        mainClock.autoAdvance = false
        backStack.removeAt(backStack.lastIndex)
        repeat(3) { mainClock.advanceTimeByFrame() }
        onNodeWithText("sheet a").performClick()
        mainClock.advanceTimeByFrame()

        assertEquals(0, sheetTaps)
    }

    @Test
    fun aClosedEditorGivesUpFocusWhileItSlidesOut() = runComposeUiTest {
        showSheets()
        runOnIdle { backStack.add(SheetKey("a")) }
        waitForIdle()
        runOnIdle { fieldFocus.requestFocus() }
        onNodeWithTag(FIELD).assertIsFocused()

        mainClock.autoAdvance = false
        backStack.removeAt(backStack.lastIndex)
        repeat(3) { mainClock.advanceTimeByFrame() }

        onNodeWithTag(FIELD).assertIsNotFocused()
    }

    private companion object {
        const val LIST = "list"
        const val FIELD = "field"
        val TWO_PANE = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 2)
    }
}
