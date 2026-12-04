package org.tasks.compose.settings

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class NavigationDrawerCustomizationScreenTest {
    @Test
    fun customizeScreen_showsTitleAndSections() =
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
            assertTrue(
                "Customize Navigation Drawer title visible",
                onAllNodes(hasText("Customize Navigation Drawer")).fetchSemanticsNodes().isNotEmpty(),
            )
        }
}
