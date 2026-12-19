package org.tasks.compose

import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.components.SymbolIcon
import org.tasks.themes.TasksIcons
import org.tasks.themes.ThemeColorSpring
import org.tasks.themes.floatingBarColors
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.navigation_drawer
import tasks.kmp.generated.resources.new_task
import tasks.kmp.generated.resources.search
import tasks.kmp.generated.resources.sort_mode

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FloatingToolbar(
    showMenuButton: Boolean = true,
    onMenuClick: () -> Unit,
    onSortClick: () -> Unit,
    showSortButton: Boolean = true,
    onSearchClick: (() -> Unit)? = null,
    onAddClick: () -> Unit,
    scrollBehavior: FloatingToolbarScrollBehavior? = null,
    fabContainerColor: Color = Color.Unspecified,
    fabContentColor: Color = Color.Unspecified,
    filterTint: Int = 0,
    modifier: Modifier = Modifier,
) {
    val barColors = floatingBarColors(filterTint)
    val resolvedFabContainer by animateColorAsState(
        targetValue = fabContainerColor.takeOrElse { MaterialTheme.colorScheme.primaryContainer },
        animationSpec = ThemeColorSpring,
        label = "fabContainerColor",
    )
    val resolvedFabContent by animateColorAsState(
        targetValue = fabContentColor.takeOrElse { MaterialTheme.colorScheme.onPrimaryContainer },
        animationSpec = ThemeColorSpring,
        label = "fabContentColor",
    )
    HorizontalFloatingToolbar(
        expanded = true,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddClick,
                containerColor = resolvedFabContainer,
                contentColor = resolvedFabContent,
            ) {
                SymbolIcon(TasksIcons.ADD, contentDescription = stringResource(Res.string.new_task))
            }
        },
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
            toolbarContainerColor = barColors.container,
            toolbarContentColor = barColors.content,
        ),
        scrollBehavior = scrollBehavior,
        modifier = modifier,
    ) {
        if (showMenuButton) {
            IconButton(onClick = onMenuClick) {
                SymbolIcon(TasksIcons.MENU, contentDescription = stringResource(Res.string.navigation_drawer))
            }
        }
        if (showSortButton) {
            IconButton(onClick = onSortClick) {
                SymbolIcon(TasksIcons.SWAP_VERT, contentDescription = stringResource(Res.string.sort_mode))
            }
        }
        if (onSearchClick != null) {
            IconButton(onClick = onSearchClick) {
                SymbolIcon(TasksIcons.SEARCH, contentDescription = stringResource(Res.string.search))
            }
        }
    }
}
