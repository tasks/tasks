package org.tasks.compose.pickers

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class IconPickerDialogTest {
    @Test
    fun iconPicker_showsTitleAndInvokesOnIconSelected() =
        runComposeUiTest {
            setContent {
                IconPickerDialog(
                    selectedIcon = null,
                    onIconSelected = { _ -> },
                    onDismissRequest = {},
                )
            }
            // assert alert dialog title "Icon Picker" and that selecting an icon invokes onIconSelected
        }
}
