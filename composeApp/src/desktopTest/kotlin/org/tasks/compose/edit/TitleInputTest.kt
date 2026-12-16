package org.tasks.compose.edit

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class TitleInputTest {
    @Test
    fun enterSubmitsTheOriginalHighlightedTextOnce() = runComposeUiTest {
        val input = "trash 9am"
        var title by mutableStateOf("")
        val submitted = mutableListOf<String>()
        setContent {
            MaterialTheme {
                MarkdownEditField(
                    value = title,
                    onValueChange = { title = it },
                    textStyle = MaterialTheme.typography.headlineSmall,
                    placeholder = "Title",
                    highlight = if (title.endsWith("9am")) title.length - 3 until title.length else null,
                    onSubmit = { submitted.add(title) },
                )
            }
        }
        val field = onNode(hasSetTextAction())
        field.performClick()
        field.performTextInput(input)
        field.performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        assertEquals(listOf(input), submitted)

        field.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }
        waitForIdle()
        assertEquals("$input\n", title)
        assertEquals(1, submitted.size)

        field.performImeAction()
        waitForIdle()
        assertEquals(listOf(input, "$input\n"), submitted)
    }
}
