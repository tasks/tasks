package org.tasks.compose.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsListTapTest {
    @Test
    fun tappingTheOpenPageLeavesItAlone() {
        assertEquals(SettingsListTap.Ignore, settingsListTap(open = "a", tapped = "a", unsavedChanges = false))
    }

    @Test
    fun tappingTheOpenPageWithUnsavedChangesLeavesItAlone() {
        assertEquals(SettingsListTap.Ignore, settingsListTap(open = "a", tapped = "a", unsavedChanges = true))
    }

    @Test
    fun tappingAnotherPageOpensIt() {
        assertEquals(SettingsListTap.Open, settingsListTap(open = "a", tapped = "b", unsavedChanges = false))
    }

    @Test
    fun tappingAPageWithNothingOpenOpensIt() {
        assertEquals(SettingsListTap.Open, settingsListTap(open = null, tapped = "b", unsavedChanges = false))
    }

    @Test
    fun tappingAnotherPageWithUnsavedChangesAsksFirst() {
        assertEquals(SettingsListTap.Confirm, settingsListTap(open = "a", tapped = "b", unsavedChanges = true))
    }
}
