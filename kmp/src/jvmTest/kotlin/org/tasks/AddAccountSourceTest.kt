package org.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class AddAccountSourceTest {
    @Test
    fun addingAnAccountFromTheWelcomeScreenIsOnboarding() {
        assertEquals("onboarding", listOf(WelcomeDestination, AddAccountDestination).addAccountSource)
    }

    @Test
    fun addingAnAccountFromSettingsIsSettings() {
        assertEquals(
            "settings",
            listOf(TaskListDestination, SettingsDestination, AddAccountDestination).addAccountSource,
        )
    }

    @Test
    fun addingAnAccountFromTheTaskListIsSettings() {
        assertEquals("settings", listOf(TaskListDestination, AddAccountDestination).addAccountSource)
    }
}
