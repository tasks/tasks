package org.tasks

import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchNavigationTest {
    private val editor = TaskEditDestination(taskId = 1L, remoteId = "launched")
    private val other = TaskEditDestination(taskId = 2L, remoteId = "other")

    @Test
    fun aLaunchLeavesSettingsAndEditorsBehind() {
        val backStack = mutableListOf<NavKey>(TaskListDestination, editor, SettingsDestination)

        assertTrue(backStack.popForLaunch(closeSearch = false))
        assertEquals(listOf<NavKey>(TaskListDestination), backStack)
    }

    @Test
    fun aLaunchLeavesSignInAndTheBoardBehind() {
        val backStack = mutableListOf<NavKey>(
            TaskListDestination,
            BoardDestination,
            SettingsDestination,
            LinkDesktopDestination,
            CaldavSignInDestination,
            EtebaseSignInDestination,
        )

        assertTrue(backStack.popForLaunch(closeSearch = false))
        assertEquals(listOf<NavKey>(TaskListDestination), backStack)
    }

    @Test
    fun aTaskLaunchStaysInSearch() {
        val backStack = mutableListOf<NavKey>(TaskListDestination, SearchDestination, editor)

        assertTrue(backStack.popForLaunch(closeSearch = false))
        assertEquals(listOf(TaskListDestination, SearchDestination), backStack)
    }

    @Test
    fun aFilterLaunchClosesSearch() {
        val backStack = mutableListOf<NavKey>(TaskListDestination, SearchDestination, editor)

        assertTrue(backStack.popForLaunch(closeSearch = true))
        assertEquals(listOf<NavKey>(TaskListDestination), backStack)
    }

    @Test
    fun aLaunchDoesNotInterruptCloudOnboarding() {
        val backStack = mutableListOf<NavKey>(TaskListDestination, SubscriptionOnboardingDestination)

        assertFalse(backStack.popForLaunch(closeSearch = true))
        assertEquals(listOf(TaskListDestination, SubscriptionOnboardingDestination), backStack)
    }

    @Test
    fun aLaunchDoesNotInterruptThePaywall() {
        val pricing = mutableListOf<NavKey>(TaskListDestination, editor, PricingDestination(source = "test"))

        assertFalse(pricing.popForLaunch(closeSearch = false))
        assertEquals(3, pricing.size)
    }

    @Test
    fun aLaunchDoesNotInterruptAddingAnAccount() {
        val backStack = mutableListOf<NavKey>(TaskListDestination, AddAccountDestination, CaldavSignInDestination)

        assertFalse(backStack.popForLaunch(closeSearch = false))
        assertEquals(listOf(TaskListDestination, AddAccountDestination, CaldavSignInDestination), backStack)
    }

    @Test
    fun aLaunchWaitsOutThePaywall() {
        val backStack = listOf(TaskListDestination, PricingDestination(source = "test"))

        assertFalse(backStack.acceptsLaunch(closeSearch = false))
        assertTrue(backStack.dropLast(1).acceptsLaunch(closeSearch = false))
    }

    @Test
    fun withoutATaskListNothingIsPopped() {
        val backStack = mutableListOf<NavKey>(WelcomeDestination, AddAccountDestination)

        assertFalse(backStack.popForLaunch(closeSearch = true))
        assertEquals(listOf(WelcomeDestination, AddAccountDestination), backStack)
    }

    @Test
    fun closingTheLaunchedTaskReportsIt() {
        val backStack = mutableListOf<NavKey>(TaskListDestination, editor)

        assertTrue(backStack.closeLaunchedTask(editor, "launched"))
        assertEquals(listOf<NavKey>(TaskListDestination), backStack)
    }

    @Test
    fun closingAnotherTaskIsNotTheLaunchedOne() {
        val backStack = mutableListOf<NavKey>(TaskListDestination, other)

        assertFalse(backStack.closeLaunchedTask(other, "launched"))
        assertEquals(listOf<NavKey>(TaskListDestination), backStack)
    }

    @Test
    fun closingAnEditorThatIsNotOnTopChangesNothing() {
        val backStack = mutableListOf<NavKey>(TaskListDestination, editor, SettingsDestination)

        assertFalse(backStack.closeLaunchedTask(editor, "launched"))
        assertEquals(listOf(TaskListDestination, editor, SettingsDestination), backStack)
    }

    @Test
    fun theLaunchedTaskIsFoundUnderOtherScreens() {
        assertTrue(listOf(TaskListDestination, editor, SettingsDestination).hasLaunchedTask("launched"))
    }

    @Test
    fun anotherTaskIsNotTheLaunchedOne() {
        assertFalse(listOf(TaskListDestination, other).hasLaunchedTask("launched"))
    }
}
