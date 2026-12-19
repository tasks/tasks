package org.tasks.themes

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class FilterThemeTest {
    @Test
    fun followsTheFiltersColorButKeepsTheBackgrounds() = runComposeUiTest {
        var tint by mutableStateOf(0)
        lateinit var app: ColorScheme
        lateinit var filter: ColorScheme
        setContent {
            TasksTheme(theme = BaseTheme.LIGHT) {
                app = MaterialTheme.colorScheme
                FilterTheme(tint = tint) { filter = MaterialTheme.colorScheme }
            }
        }
        waitForIdle()
        assertSame(app, filter)

        tint = 0xFF4CAF50.toInt()
        waitForIdle()

        assertNotEquals(app.primaryContainer, filter.primaryContainer)
        assertEquals(app.background, filter.background)
        assertEquals(app.surface, filter.surface)
    }
}
