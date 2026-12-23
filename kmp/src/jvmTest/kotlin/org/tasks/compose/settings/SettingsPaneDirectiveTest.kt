package org.tasks.compose.settings

import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsPaneDirectiveTest {
    private fun panes(widthDp: Float, heightDp: Float) = settingsPaneDirective(
        WindowAdaptiveInfo(
            WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(widthDp = widthDp, heightDp = heightDp),
            Posture(),
        )
    ).maxHorizontalPartitions

    @Test
    fun aPhoneShowsOnePane() {
        assertEquals(1, panes(widthDp = 411f, heightDp = 891f))
    }

    @Test
    fun anUnfoldedFoldShowsOnePane() {
        assertEquals(1, panes(widthDp = 690f, heightDp = 829f))
    }

    @Test
    fun anUnfoldedFoldInLandscapeShowsOnePane() {
        assertEquals(1, panes(widthDp = 829f, heightDp = 690f))
    }

    @Test
    fun aPhoneInLandscapeShowsTwoPanes() {
        assertEquals(2, panes(widthDp = 891f, heightDp = 411f))
    }

    @Test
    fun aWideWindowShowsTwoPanes() {
        assertEquals(2, panes(widthDp = 1280f, heightDp = 800f))
    }
}
