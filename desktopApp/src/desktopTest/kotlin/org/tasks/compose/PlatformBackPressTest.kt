package org.tasks.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class PlatformBackPressTest {

    @Test
    fun aBackPressGoesToTheInnermostEnabledHandler() = runComposeUiTest {
        var outer = 0
        var inner = 0
        var innerEnabled by mutableStateOf(true)
        lateinit var backPress: () -> Unit
        setContent {
            PlatformBackHandler(enabled = true) { outer++ }
            PlatformBackHandler(enabled = innerEnabled) { inner++ }
            backPress = rememberPlatformBackPress()
        }

        runOnIdle { backPress() }
        innerEnabled = false
        waitForIdle()
        runOnIdle { backPress() }

        assertEquals(1, inner)
        assertEquals(1, outer)
    }
}
