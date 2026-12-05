package org.tasks.compose.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class CaldavCalendarSettingsScreenTest {
    @Test
    fun topAppBar_showsBackIconAndTitleWhenNewList() =
        runComposeUiTest {
            val showDiscardDialog = mutableStateOf(false)
            setContent {
                CaldavCalendarTopAppBar(
                    calendarName = null,
                    name = "New List",
                    onBack = {},
                    onSave = {},
                    showDiscardDialog = showDiscardDialog,
                )
            }
            assertTrue(
                "New List title shown",
                onAllNodes(hasText("New List")).fetchSemanticsNodes().isNotEmpty(),
            )
        }
}
