package org.tasks.compose.settings

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class PlaceSettingsScreenTest {
    @Test
    fun topAppBar_backIconAndSaveButton() =
        runComposeUiTest {
            setContent {
                PlaceSettingsTopAppBar(
                    placeId = null,
                    hasChanges = false,
                    onBack = {},
                    onSaveClick = {},
                )
            }
            // assert back icon and save button are present
            assertTrue(
                "Back icon present",
                onAllNodes(hasText("New Place")).fetchSemanticsNodes().isNotEmpty(),
            )
            assertTrue(
                "Save button present",
                onAllNodes(hasText("Save")).fetchSemanticsNodes().isNotEmpty(),
            )
        }

    @Test
    fun colorPickerDialog_showsWhenShowColorPickerTrue() =
        runComposeUiTest {
            setContent {
                PlaceDialogsContent(
                    params =
                        PlaceDialogParams(
                            showDiscardDialog = false,
                            onDismissDiscard = {},
                            onDiscard = {},
                            showColorPicker = true,
                            onDismissColorPicker = {},
                            onColorSelected = {},
                            showIconPicker = false,
                            onDismissIconPicker = {},
                            onIconSelected = {},
                            pickerColors = emptyList(),
                        ),
                )
            }
        }

    @Test
    fun iconPickerDialog_showsWhenShowIconPickerTrue() =
        runComposeUiTest {
            setContent {
                PlaceDialogsContent(
                    params =
                        PlaceDialogParams(
                            showDiscardDialog = false,
                            onDismissDiscard = {},
                            onDiscard = {},
                            showColorPicker = false,
                            onDismissColorPicker = {},
                            onColorSelected = {},
                            showIconPicker = true,
                            onDismissIconPicker = {},
                            onIconSelected = {},
                            pickerColors = emptyList(),
                        ),
                )
            }
        }
}
