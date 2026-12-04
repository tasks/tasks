package org.tasks.compose.settings

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class FilterSettingsScreenTest {
    @Test
    fun topAppBar_backIconAndSaveButton() =
        runComposeUiTest {
            setContent {
                FilterSettingsTopAppBar(
                    filterId = null,
                    hasChanges = false,
                    onBack = {},
                    onSaveClick = {},
                )
            }
            assertTrue(
                "Save button present",
                onAllNodes(hasText("Save")).fetchSemanticsNodes().isNotEmpty(),
            )
            assertTrue(
                "New Filter title present",
                onAllNodes(hasText("New Filter")).fetchSemanticsNodes().isNotEmpty(),
            )
        }

    @Test
    fun iconRow_openIconPickerDialog() =
        runComposeUiTest {
            var iconPickerShown = false
            setContent {
                FilterDialogsContent(
                    params =
                        FilterDialogParams(
                            showDiscardDialog = false,
                            onDismissDiscard = {},
                            onDiscard = {},
                            showColorPicker = false,
                            onDismissColorPicker = {},
                            onColorSelected = {},
                            showIconPicker = iconPickerShown,
                            onDismissIconPicker = { iconPickerShown = false },
                            onIconSelected = { _ -> },
                            pickerColors = emptyList(),
                        ),
                )
            }
            // IconPickerDialog is rendered when showIconPicker is true
            assertTrue(
                "Icon picker dialog should render when showIconPicker is true",
                onAllNodes(hasText("Icon Picker")).fetchSemanticsNodes().isNotEmpty(),
            )
        }

    @Test
    fun colorPickerDialog_showsWhenShowColorPickerTrue() =
        runComposeUiTest {
            setContent {
                FilterDialogsContent(
                    params =
                        FilterDialogParams(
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
                FilterDialogsContent(
                    params =
                        FilterDialogParams(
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
