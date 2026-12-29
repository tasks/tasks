package org.tasks.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class SharedHorizontalDragTest {
    private var taps = 0
    private var dragged = 0f
    private var stops = 0

    private fun androidx.compose.ui.test.ComposeUiTest.showPanes() {
        setContent {
            Row(Modifier.height(200.dp)) {
                Box(Modifier.width(100.dp).fillMaxHeight().testTag(SIDEBAR).clickable { taps++ })
                Box(
                    Modifier
                        .width(12.dp)
                        .requiredWidth(48.dp)
                        .fillMaxHeight()
                        .horizontalResizeCursor()
                        .sharedHorizontalDrag(
                            interactionSource = MutableInteractionSource(),
                            onDelta = { dragged += it },
                            onDragStopped = { stops++ },
                        )
                )
                Box(Modifier.width(100.dp).fillMaxHeight().testTag(LIST))
            }
        }
    }

    @Test
    fun theHandleTakesOnlyTheGapInTheLayout() = runComposeUiTest {
        showPanes()

        onNodeWithTag(LIST).assertLeftPositionInRootIsEqualTo(112.dp)
    }

    @Test
    fun aTapUnderTheOverhangReachesThePaneBeneath() = runComposeUiTest {
        showPanes()

        onNodeWithTag(SIDEBAR).performTouchInput { click(Offset(right - 5.dp.toPx(), centerY)) }
        waitForIdle()

        assertEquals(1, taps)
    }

    @Test
    fun aMouseClickUnderTheOverhangReachesThePaneBeneath() = runComposeUiTest {
        showPanes()

        onNodeWithTag(SIDEBAR).performMouseInput { click(Offset(right - 5.dp.toPx(), centerY)) }
        waitForIdle()

        assertEquals(1, taps)
    }

    @Test
    fun aSidewaysDragFromTheOverhangResizes() = runComposeUiTest {
        showPanes()

        onNodeWithTag(SIDEBAR).performTouchInput {
            swipe(Offset(right - 5.dp.toPx(), centerY), Offset(right + 60.dp.toPx(), centerY))
        }
        waitForIdle()

        assertTrue(dragged > 0f)
        assertEquals(1, stops)
        assertEquals(0, taps)
    }

    private companion object {
        const val SIDEBAR = "sidebar"
        const val LIST = "list"
    }
}
