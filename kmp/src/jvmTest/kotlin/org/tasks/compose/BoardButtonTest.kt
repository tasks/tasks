package org.tasks.compose

import org.junit.Assert.assertTrue
import org.junit.Test

class BoardButtonTest {
    @Test
    fun theDesktopTaskListOffersTheBoard() {
        assertTrue(showBoardButton(spatial = false, xr = false, mediumWindow = false))
    }
}
