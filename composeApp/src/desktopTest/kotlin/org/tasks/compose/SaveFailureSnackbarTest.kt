package org.tasks.compose

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.viewmodel.PendingTaskSaves

@OptIn(ExperimentalTestApi::class)
class SaveFailureSnackbarTest {
    private val pendingSaves = PendingTaskSaves(CoroutineScope(Dispatchers.Unconfined))

    @Test
    fun aFailedSaveShowsTheSnackbar() = runDesktopComposeUiTest {
        setContent { MaterialTheme { SaveFailureSnackbar(pendingSaves) } }

        pendingSaves.reportSaveFailure()

        waitUntil { onAllNodesWithText(MESSAGE).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(MESSAGE).assertExists()
    }

    @Test
    fun aFailureReportedBeforeTheSnackbarAppearsIsStillShown() = runDesktopComposeUiTest {
        pendingSaves.reportSaveFailure()

        setContent { MaterialTheme { SaveFailureSnackbar(pendingSaves) } }

        waitUntil { onAllNodesWithText(MESSAGE).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun nothingIsShownWithoutAFailure() = runDesktopComposeUiTest {
        setContent { MaterialTheme { SaveFailureSnackbar(pendingSaves) } }

        waitForIdle()
        assertEquals(0, onAllNodesWithText(MESSAGE).fetchSemanticsNodes().size)
    }

    private companion object {
        const val MESSAGE = "Failed to save task"
    }
}
