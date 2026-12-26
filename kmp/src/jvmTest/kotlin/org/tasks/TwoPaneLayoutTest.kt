package org.tasks

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoPaneLayoutTest {
    @Test
    fun aPhoneShowsOnePane() {
        assertFalse(isTwoPaneLayout(windowWidth = 411.dp, paneAreaWidth = 411.dp))
    }

    @Test
    fun anUnfoldedFoldShowsOnePane() {
        assertFalse(isTwoPaneLayout(windowWidth = 690.dp, paneAreaWidth = 690.dp))
    }

    @Test
    fun anExpandedWindowTooNarrowBesideTheSidebarShowsOnePane() {
        assertFalse(isTwoPaneLayout(windowWidth = 880.dp, paneAreaWidth = 620.dp))
    }

    @Test
    fun aWideWindowShowsTwoPanes() {
        assertTrue(isTwoPaneLayout(windowWidth = 1280.dp, paneAreaWidth = 1000.dp))
    }

    @Test
    fun twoPanesFitOnceTheListTheGutterAndTheEditorDo() {
        assertFalse(isTwoPaneLayout(windowWidth = 900.dp, paneAreaWidth = 655.dp))
        assertTrue(isTwoPaneLayout(windowWidth = 900.dp, paneAreaWidth = 656.dp))
    }
}
