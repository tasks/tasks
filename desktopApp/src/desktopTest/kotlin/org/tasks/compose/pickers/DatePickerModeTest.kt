package org.tasks.compose.pickers

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import org.junit.Test
import org.tasks.themes.TestTags

@OptIn(ExperimentalTestApi::class)
class DatePickerModeTest {
    @Test
    fun autoCloseAllowsSwitchingModes() = runDesktopComposeUiTest(width = 410, height = 850) {
        setContent {
            MaterialTheme {
                DueDatePickerSheet(
                    initialDay = NO_DAY,
                    initialTime = NO_TIME,
                    is24Hour = true,
                    autoClose = true,
                    initialDateInputMode = true,
                    onSelected = { _, _ -> error("Unexpected selection") },
                    onDismiss = { error("Unexpected dismissal") },
                )
            }
        }
        onAllNodes(hasSetTextAction()).assertCountEquals(0)
        onNodeWithTag(TestTags.DATE_PICKER_OK).assertDoesNotExist()
        onNodeWithContentDescription("Switch to text input mode").assertIsDisplayed().performClick()
        onNode(hasSetTextAction()).assertIsDisplayed()
        onNodeWithContentDescription("Switch to calendar input mode").performClick()
        onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }
}
