package org.tasks.compose.settings

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class NavigationDrawerCustomizationScreenTest {
    @Test
    fun customizeScreen_rendersWithoutCrash() =
        runComposeUiTest {
            setContent {
                NavigationDrawerCustomization(
                    items = emptyList(),
                    collapsedSections = emptySet(),
                    callbacks =
                        NavigationDrawerCustomizationCallbacks(
                            onToggleCollapse = {},
                            onCreateNew = { _ -> },
                            onReorder = { _, _ -> },
                            onItemClick = { },
                        ),
                    onBack = {},
                )
            }
            // The composable renders a LazyColumn; verify it does so without error
        }
}
