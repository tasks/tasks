package org.tasks.compose.settings

import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3AdaptiveApi::class)
class SettingsNavDisplayTest {

    @Test
    fun reopeningAnAccountStartsAFreshViewModel() = runComposeUiTest {
        val backStack = SettingsBackStack()
        val seen = mutableListOf<Pair<SettingsPane, Int>>()
        setContent { Settings(backStack, onPane = { seen += it }) }

        runOnIdle { backStack.open(ACCOUNT) }
        onNodeWithText(ACCOUNT_LABEL, substring = true).assertIsDisplayed()
        runOnIdle { backStack.back() }
        runOnIdle { backStack.open(ACCOUNT) }
        onNodeWithText(ACCOUNT_LABEL, substring = true).assertIsDisplayed()

        assertEquals(2, seen.idsFor(ACCOUNT).size)
    }

    @Test
    fun theSameVisitKeepsItsViewModel() = runComposeUiTest {
        val backStack = SettingsBackStack()
        val seen = mutableListOf<Pair<SettingsPane, Int>>()
        setContent { Settings(backStack, onPane = { seen += it }) }

        runOnIdle { backStack.open(ACCOUNT) }
        runOnIdle { backStack.push(SettingsDestination.McpServer) }
        runOnIdle { backStack.back() }
        onNodeWithText(ACCOUNT_LABEL, substring = true).assertIsDisplayed()

        assertEquals(1, seen.idsFor(ACCOUNT).size)
    }

    @Test
    fun switchingAccountsGivesEachItsOwnViewModel() = runComposeUiTest {
        val backStack = SettingsBackStack()
        val seen = mutableListOf<Pair<SettingsPane, Int>>()
        setContent { Settings(backStack, onPane = { seen += it }) }

        runOnIdle { backStack.open(ACCOUNT) }
        runOnIdle { backStack.open(OTHER_ACCOUNT) }
        onNodeWithText(OTHER_ACCOUNT_LABEL, substring = true).assertIsDisplayed()

        assertNotEquals(seen.idsFor(ACCOUNT), seen.idsFor(OTHER_ACCOUNT))
    }

    @Test
    fun backOnTheListLeavesSettings() = runComposeUiTest {
        val backStack = SettingsBackStack()
        var exited = false
        setContent { Settings(backStack, onExit = { exited = true }) }

        runOnIdle { backStack.open(ACCOUNT) }
        runOnIdle { backStack.back() }
        onNodeWithText(LIST).assertIsDisplayed()
        assertEquals(0, onAllNodes(hasText(ACCOUNT_LABEL, substring = true)).fetchSemanticsNodes().size)
        assertEquals(false, exited)
    }

    @Test
    fun systemBackFromASubPageReturnsToThePageItCameFrom() = runComposeUiTest {
        val backStack = SettingsBackStack()
        setContent { Settings(backStack) }

        runOnIdle { backStack.open(SettingsDestination.WorksWith) }
        runOnIdle { backStack.push(SettingsDestination.McpServer) }
        runOnIdle { back.backCompleted() }
        waitForIdle()

        assertEquals(listOf(SettingsHome, SettingsDestination.WorksWith), backStack.entries.toList())
    }

    @Test
    fun systemBackFromASubPageInTwoPanesReturnsToThePageItCameFrom() = runComposeUiTest {
        val backStack = SettingsBackStack()
        setContent { Settings(backStack, directive = TWO_PANE) }

        runOnIdle { backStack.open(SettingsDestination.WorksWith) }
        runOnIdle { backStack.push(SettingsDestination.McpServer) }
        runOnIdle { back.backCompleted() }
        waitForIdle()

        assertEquals(listOf(SettingsHome, SettingsDestination.WorksWith), backStack.entries.toList())
    }

    private val back = DirectNavigationEventInput()
    private val navigationOwner = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(back) }
    }

    @androidx.compose.runtime.Composable
    private fun Settings(
        backStack: SettingsBackStack,
        onPane: (Pair<SettingsPane, Int>) -> Unit = {},
        onExit: () -> Unit = {},
        directive: PaneScaffoldDirective = SINGLE_PANE,
    ) {
        val owner = androidx.compose.runtime.remember {
            object : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }
        }
        CompositionLocalProvider(
            LocalViewModelStoreOwner provides owner,
            LocalNavigationEventDispatcherOwner provides navigationOwner,
        ) {
            SettingsNavDisplay(
                backStack = backStack,
                directive = directive,
                onExit = onExit,
                placeholder = {},
                list = { Text(LIST) },
                detail = { pane ->
                    val viewModel = viewModel { CountingViewModel() }
                    androidx.compose.runtime.SideEffect { onPane(pane to viewModel.id) }
                    Text("$pane ${viewModel.id}")
                },
            )
        }
    }

    private fun List<Pair<SettingsPane, Int>>.idsFor(pane: SettingsPane) =
        filter { it.first == pane }.map { it.second }.distinct()

    class CountingViewModel : ViewModel() {
        val id = counter.incrementAndGet()
    }

    companion object {
        private val counter = AtomicInteger()
        private const val LIST = "settings list"
        private val ACCOUNT = CaldavAccountSettingsPane(accountId = 1)
        private val OTHER_ACCOUNT = CaldavAccountSettingsPane(accountId = 2)
        private val ACCOUNT_LABEL = ACCOUNT.toString()
        private val OTHER_ACCOUNT_LABEL = OTHER_ACCOUNT.toString()
        private val TWO_PANE = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 2)
        private val SINGLE_PANE = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 1, horizontalPartitionSpacerSize = 0.dp)
    }
}
