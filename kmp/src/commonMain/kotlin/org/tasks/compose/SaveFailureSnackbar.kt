package org.tasks.compose

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import org.tasks.viewmodel.PendingTaskSaves
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.failed_to_save_task

@Composable
fun SaveFailureSnackbar(
    pendingSaves: PendingTaskSaves,
    modifier: Modifier = Modifier,
) {
    val message = stringResource(Res.string.failed_to_save_task)
    val hostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        while (true) {
            pendingSaves.saveFailures.first { it > 0 }
            hostState.showSnackbar(message)
            pendingSaves.acknowledgeSaveFailure()
        }
    }
    SnackbarHost(hostState = hostState, modifier = modifier)
}
