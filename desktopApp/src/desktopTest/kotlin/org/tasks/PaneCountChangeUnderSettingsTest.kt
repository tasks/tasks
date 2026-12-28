package org.tasks

import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import org.junit.Test

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3AdaptiveApi::class)
class PaneCountChangeUnderSettingsTest {

    @Test
    fun theListComesBackAfterTheWindowWidensWhileSettingsCoversIt() = runComposeUiTest {
        val backStack = mutableStateListOf<NavKey>(TaskListDestination)
        var twoPaneLayout by mutableStateOf(false)
        setContent {
            val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
            val directive = remember(windowAdaptiveInfo, twoPaneLayout) {
                val directive = calculatePaneScaffoldDirective(windowAdaptiveInfo)
                if (twoPaneLayout) directive else directive.copy(maxHorizontalPartitions = 1)
            }
            NavDisplay(
                backStack = backStack,
                sceneStrategies = listOf(rememberListDetailSceneStrategy(directive = directive)),
                entryProvider = entryProvider {
                    entry<TaskListDestination>(
                        metadata = ListDetailSceneStrategy.listPane(
                            detailPlaceholder = { Text(PLACEHOLDER) },
                        ),
                    ) {
                        Text(TASK_LIST)
                    }
                    entry<SettingsDestination> { Text(SETTINGS) }
                },
            )
        }

        onNodeWithText(TASK_LIST).assertIsDisplayed()
        runOnIdle { backStack.add(SettingsDestination) }
        onNodeWithText(SETTINGS).assertIsDisplayed()
        runOnIdle { twoPaneLayout = true }
        onNodeWithText(SETTINGS).assertIsDisplayed()
        runOnIdle { backStack.removeAt(backStack.lastIndex) }
        waitForIdle()

        onNodeWithText(TASK_LIST).assertIsDisplayed()
        onNodeWithText(PLACEHOLDER).assertIsDisplayed()
    }

    private companion object {
        const val TASK_LIST = "task list"
        const val SETTINGS = "settings"
        const val PLACEHOLDER = "no task selected"
    }
}
