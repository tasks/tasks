package org.tasks.compose.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackStackTest {

    @Test
    fun startsOnTheListWithNothingOpen() {
        val backStack = SettingsBackStack()

        assertEquals(listOf(SettingsHome), backStack.entries)
        assertNull(backStack.openPane)
        assertFalse(backStack.canGoBack)
    }

    @Test
    fun openingAPaneReplacesTheOneThatWasOpen() {
        val backStack = SettingsBackStack()
        backStack.open(SettingsDestination.WorksWith)
        backStack.push(SettingsDestination.McpServer)

        backStack.open(CaldavAccountSettingsPane(accountId = 1))

        assertEquals(listOf(SettingsHome, CaldavAccountSettingsPane(accountId = 1)), backStack.entries)
    }

    @Test
    fun openingThePaneThatIsAlreadyOpenKeepsIt() {
        val backStack = SettingsBackStack()
        backStack.open(SettingsDestination.WorksWith)
        backStack.push(SettingsDestination.McpServer)

        backStack.open(SettingsDestination.McpServer)

        assertEquals(
            listOf(SettingsHome, SettingsDestination.WorksWith, SettingsDestination.McpServer),
            backStack.entries,
        )
    }

    @Test
    fun pushingAPaneAlreadyOnTheStackDoesNotAddItTwice() {
        val backStack = SettingsBackStack()
        backStack.open(SettingsDestination.McpServer)

        backStack.push(SettingsDestination.McpServer)

        assertEquals(listOf(SettingsHome, SettingsDestination.McpServer), backStack.entries)
    }

    @Test
    fun backNeverLeavesTheList() {
        val backStack = SettingsBackStack()
        backStack.open(SettingsDestination.LookAndFeel)

        backStack.back()
        backStack.back()

        assertEquals(listOf(SettingsHome), backStack.entries)
    }
}
