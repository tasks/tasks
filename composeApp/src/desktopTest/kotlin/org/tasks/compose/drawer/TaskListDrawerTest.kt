package org.tasks.compose.drawer

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.tasks.themes.TasksTheme
import org.tasks.viewmodel.DrawerViewModel

@OptIn(ExperimentalTestApi::class)
class TaskListDrawerTest {
    @Test
    fun showsTheSearchButton() = runComposeUiTest {
        setContent { Drawer(showSearchButton = true) }

        onNodeWithContentDescription("Search").assertExists()
    }

    @Test
    fun hidesTheSearchButton() = runComposeUiTest {
        setContent { Drawer(showSearchButton = false) }

        onNodeWithContentDescription("Search").assertDoesNotExist()
    }

    @Test
    fun ignoresSearchTextWithoutTheSearchButton() = runComposeUiTest {
        setContent { Drawer(showSearchButton = false, query = "work") }

        onNodeWithText("Sign in").assertExists()
    }

    @Composable
    private fun Drawer(showSearchButton: Boolean, query: String = "") {
        TasksTheme {
            TaskListDrawer(
                drawerOpen = true,
                drawerState = DrawerViewModel.State(
                    drawerItems = persistentListOf(DrawerItem.SignIn),
                    menuQuery = query,
                ),
                onQueryChange = {},
                onClick = {},
                onAddClick = {},
                onErrorClick = {},
                showSearchButton = showSearchButton,
            )
        }
    }
}
