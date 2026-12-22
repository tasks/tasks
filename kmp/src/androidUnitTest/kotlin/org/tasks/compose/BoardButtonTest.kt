package org.tasks.compose

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardButtonTest {
    @Test
    fun aMediumWindowOffersTheBoard() {
        assertTrue(showBoardButton(spatial = false, xr = false, mediumWindow = true))
    }

    @Test
    fun aCompactWindowHidesTheBoard() {
        assertFalse(showBoardButton(spatial = false, xr = false, mediumWindow = false))
    }

    @Test
    fun anXrDeviceOffersTheBoardInACompactWindow() {
        assertTrue(showBoardButton(spatial = false, xr = true, mediumWindow = false))
    }

    @Test
    fun spatialModeOffersTheBoard() {
        assertTrue(showBoardButton(spatial = true, xr = false, mediumWindow = false))
    }
}
