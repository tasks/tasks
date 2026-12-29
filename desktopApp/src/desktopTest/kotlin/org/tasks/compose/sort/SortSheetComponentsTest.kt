package org.tasks.compose.sort

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Modifier
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import org.mockito.kotlin.mock
import org.tasks.InMemoryDataStore
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.preferences.SearchPreferences
import org.tasks.preferences.TasksPreferences
import org.tasks.viewmodel.SortSettingsViewModel
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.todoroo.astrid.core.SortHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.xr.SpatialDialogOptions
import org.tasks.xr.SpatialControls
import org.tasks.xr.SidePanel
import org.tasks.xr.PanelSide
import org.tasks.xr.PanelRegistration
import org.tasks.xr.LocalSpatialControls
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import org.tasks.compose.TasksModalBottomSheet
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.sort_sorting

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class)
class SortSheetComponentsTest {
    @Test
    fun pickerDialogShowsTitleAndSelectsOption() = runDesktopComposeUiTest {
        var clicked: Int? = null
        setContent {
            MaterialTheme {
                SortPickerDialog(title = Res.string.sort_sorting, onDismiss = {}) {
                    SortPicker(
                        selected = SortHelper.SORT_DUE,
                        options = sortOptions,
                        onClick = { clicked = it },
                    )
                }
            }
        }
        onNodeWithText("Sorting").assertIsDisplayed()
        onNodeWithText("By due date")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .assertIsSelected()
        onNodeWithText("By title").assertIsNotSelected().performClick()
        assertEquals(SortHelper.SORT_ALPHA, clicked)
    }

    @Test
    fun pickerDialogSizesToContent() = runDesktopComposeUiTest(width = 1400, height = 900) {
        setContent {
            MaterialTheme {
                SortPickerDialog(title = Res.string.sort_sorting, onDismiss = {}) {
                    SortPicker(
                        selected = SortHelper.SORT_DUE,
                        options = sortOptions,
                        onClick = {},
                    )
                }
            }
        }
        val due = onNodeWithText("By due date").getBoundsInRoot()
        val title = onNodeWithText("By title").getBoundsInRoot()
        assertTrue(due.right - due.left < 400.dp)
        assertEquals((due.right - due.left).value, (title.right - title.left).value, 0.5f)
    }

    @Test
    fun completedRowFollowsSubtasksAndSwitchesShareOneGroup() = runDesktopComposeUiTest(width = 600, height = 1200) {
        setContent {
            MaterialTheme {
                Column {
                    BottomSheetContent(
                        groupMode = SortHelper.GROUP_NONE,
                        sortMode = SortHelper.SORT_DUE,
                        completedMode = SortHelper.SORT_COMPLETED,
                        subtaskMode = SortHelper.SORT_DUE,
                        sortAscending = true,
                        groupAscending = true,
                        completedAscending = true,
                        subtaskAscending = true,
                        manualSort = false,
                        astridSort = false,
                        completedAtBottom = true,
                        showCompleted = true,
                        showCompletedSubtasks = true,
                        showHidden = true,
                        showCompletedAndHiddenOptions = true,
                        completedAndHiddenEnabled = true,
                        setSortAscending = {},
                        setGroupAscending = {},
                        setCompletedAscending = {},
                        setSubtaskAscending = {},
                        setCompletedAtBottom = {},
                        setShowCompleted = {},
                        setShowCompletedSubtasks = {},
                        setShowHidden = {},
                        clickGroupMode = {},
                        clickSortMode = {},
                        clickCompletedMode = {},
                        clickSubtaskMode = {},
                    )
                }
            }
        }
        fun top(text: String) = onNodeWithText(text).getBoundsInRoot().top
        fun bottom(text: String) = onNodeWithText(text).getBoundsInRoot().bottom
        assertTrue(top("Subtasks") < top("Completed"))
        assertTrue(top("Completed") < top("Show unstarted"))
        assertEquals(
            (top("Show completed") - bottom("Show unstarted")).value,
            (top("Show completed subtasks") - bottom("Show completed")).value,
            0.5f,
        )
    }

    @Test
    fun openPickerSurvivesStateRestoration() = runDesktopComposeUiTest(width = 600, height = 1200) {
        val viewModel = SortSettingsViewModel(
            preferences = DefaultQueryPreferences(),
            reporting = mock(),
            refreshBroadcaster = mock(),
        )
        var composed by mutableStateOf(true)
        setContent {
            MaterialTheme {
                val holder = rememberSaveableStateHolder()
                if (composed) {
                    holder.SaveableStateProvider("sort") {
                        SortSheetHost(
                            showSortSheet = true,
                            onDismiss = {},
                            sortState = viewModel.state.collectAsState().value,
                            sortViewModel = viewModel,
                            completedAndHiddenEnabled = true,
                        )
                    }
                }
            }
        }
        val radios = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        onNodeWithText("Grouping").performClick()
        onAllNodes(radios).assertCountEquals(groupOptions.size)

        composed = false
        waitForIdle()
        onAllNodes(radios).assertCountEquals(0)
        composed = true
        waitForIdle()

        onAllNodes(radios).assertCountEquals(groupOptions.size)
    }

    @Test
    fun searchOnlyOffersTheSortAndWhichCompletedAndUnstartedTasksToShow() = runDesktopComposeUiTest(width = 600, height = 1200) {
        val preferences = SearchPreferences(DefaultQueryPreferences(), TasksPreferences(InMemoryDataStore()))
        val viewModel = SortSettingsViewModel(
            preferences = preferences,
            reporting = mock(),
            refreshBroadcaster = mock(),
        )
        setContent {
            MaterialTheme {
                SortSheetHost(
                    showSortSheet = true,
                    onDismiss = {},
                    sortState = viewModel.state.collectAsState().value,
                    sortViewModel = viewModel,
                    completedAndHiddenEnabled = true,
                    searching = true,
                )
            }
        }

        listOf(
            "Grouping",
            "Subtasks",
            "Completed",
            "Show completed subtasks",
            "Ascending",
            "Descending",
        ).forEach { onAllNodes(hasText(it)).assertCountEquals(0) }
        onNodeWithText("Best match").assertIsDisplayed()

        onNodeWithText("Move completed tasks to bottom").performClick()
        assertEquals(true, preferences.completedTasksAtBottom)
        onNodeWithText("Show unstarted").performClick()
        onNodeWithText("Show completed").performClick()
        assertEquals(false, preferences.showHidden)
        assertEquals(false, preferences.showCompleted)
        onAllNodes(hasText("Move completed tasks to bottom")).assertCountEquals(0)
    }

    @Test
    fun searchCanSortByBestMatchOrAnythingButMyOrder() = runDesktopComposeUiTest(width = 600, height = 1200) {
        val preferences = SearchPreferences(DefaultQueryPreferences(), TasksPreferences(InMemoryDataStore()))
        val viewModel = SortSettingsViewModel(
            preferences = preferences,
            reporting = mock(),
            refreshBroadcaster = mock(),
        )
        setContent {
            MaterialTheme {
                SortSheetHost(
                    showSortSheet = true,
                    onDismiss = {},
                    sortState = viewModel.state.collectAsState().value,
                    sortViewModel = viewModel,
                    completedAndHiddenEnabled = true,
                    searching = true,
                )
            }
        }
        val bestMatch = hasText("Best match") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)

        onNodeWithText("Sorting").performClick()
        onNode(bestMatch).assertIsSelected()
        onAllNodes(hasText("My order")).assertCountEquals(0)
        onNodeWithText("By start date").performClick()
        assertEquals(SortHelper.SORT_START, preferences.sortMode)
        onAllNodes(hasText("Ascending")).assertCountEquals(1)
        onNodeWithText("Move completed tasks to bottom").assertIsDisplayed()

        onNodeWithText("Sorting").performClick()
        onNode(bestMatch).performClick()
        assertEquals(SortHelper.SORT_BEST_MATCH, preferences.sortMode)
        onAllNodes(hasText("Ascending")).assertCountEquals(0)
    }

    @Test
    fun fullSpacePickerOpensInsideTheSheet() = runDesktopComposeUiTest(width = 600, height = 1200) {
        val viewModel = SortSettingsViewModel(
            preferences = DefaultQueryPreferences(),
            reporting = mock(),
            refreshBroadcaster = mock(),
        )
        val spatial = FullSpaceControls()
        setContent {
            CompositionLocalProvider(LocalSpatialControls provides spatial) {
                MaterialTheme {
                    SortSheetHost(
                        showSortSheet = true,
                        onDismiss = {},
                        sortState = viewModel.state.collectAsState().value,
                        sortViewModel = viewModel,
                        completedAndHiddenEnabled = true,
                    )
                }
            }
        }
        val radios = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        onNodeWithText("Grouping").performClick()
        waitForIdle()
        assertEquals(1, spatial.dialogs)
        onAllNodes(radios).assertCountEquals(groupOptions.size)
        onNodeWithContentDescription("Back").assertIsDisplayed()

        onNodeWithText("By due date").performClick()
        waitForIdle()
        onAllNodes(radios).assertCountEquals(0)
        onNodeWithText("Sorting").assertIsDisplayed()
        assertEquals(1, spatial.dialogs)
    }

    private class FullSpaceControls : SpatialControls {
        var dialogs = 0
        override val isFullSpace = true
        override fun requestFullSpace() {}
        override fun requestHomeSpace() {}
        override fun holdFullSpace() = PanelRegistration {}
        override fun showSidePanel(side: PanelSide, panel: SidePanel) = PanelRegistration {}

        @Composable
        override fun Dialog(onDismiss: () -> Unit, options: SpatialDialogOptions, content: @Composable () -> Unit) {
            DisposableEffect(Unit) {
                dialogs++
                onDispose { dialogs-- }
            }
            content()
        }
    }

    @Test
    fun orderingButtonIsAButton() = runDesktopComposeUiTest {
        var clicks = 0
        setContent {
            MaterialTheme {
                OrderingButton(ascending = true, onClick = { clicks++ })
            }
        }
        onNodeWithText("Ascending")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun sortSheetWidthIsCapped() = runDesktopComposeUiTest(width = 1400, height = 900) {
        setContent {
            MaterialTheme {
                TasksModalBottomSheet(
                    onDismissRequest = {},
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    sheetMaxWidth = SortSheetMaxWidth,
                ) {
                    Box(Modifier.testTag("content").fillMaxWidth().height(100.dp))
                }
            }
        }
        val bounds = onNodeWithTag("content", useUnmergedTree = true).getBoundsInRoot()
        assertTrue(bounds.right - bounds.left <= SortSheetMaxWidth)
        assertTrue(bounds.right - bounds.left > SortSheetMaxWidth - 1.dp)
    }
}
