package org.tasks.compose.home

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldRole
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.adaptive.navigation.ThreePaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.dp
import org.tasks.data.entity.Task
import timber.log.Timber

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun rememberTaskPaneNavigator(task: Task?): ThreePaneScaffoldNavigator<Any> {
    val navigator = rememberListDetailPaneScaffoldNavigator(
        calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(
            windowAdaptiveInfo = currentWindowAdaptiveInfo(),
        ).copy(
            horizontalPartitionSpacerSize = 0.dp,
            verticalPartitionSpacerSize = 0.dp,
        )
    )
    LaunchedEffect(task) {
        val pane = if (task == null) {
            ThreePaneScaffoldRole.Secondary
        } else {
            ThreePaneScaffoldRole.Primary
        }
        Timber.d("Navigating to $pane")
        navigator.navigateTo(pane = pane)
    }
    return navigator
}
