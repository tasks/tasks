package org.tasks.compose.settings

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.tasks.billing.PlayRestoreOutcome
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.error_billing_unavailable
import tasks.kmp.generated.resources.error_no_google_play_subscription
import tasks.kmp.generated.resources.purchases_restored
import tasks.kmp.generated.resources.retry

@Composable
internal fun GooglePlayTab(
    onRestore: suspend () -> PlayRestoreOutcome,
    onBack: () -> Unit,
    successButtonText: String? = null,
) {
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var outcome by rememberSaveable { mutableStateOf<PlayRestoreOutcome?>(null) }
    LaunchedEffect(attempt) {
        if (outcome == null) {
            outcome = onRestore()
        }
    }
    val retry: () -> Unit = {
        outcome = null
        attempt++
    }
    when (outcome) {
        null -> CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        PlayRestoreOutcome.Restored -> SuccessContent(
            onBack = onBack,
            message = stringResource(Res.string.purchases_restored),
            buttonText = successButtonText,
        )
        PlayRestoreOutcome.NothingToRestore -> MessageStep(
            message = stringResource(Res.string.error_no_google_play_subscription),
            actionLabel = stringResource(Res.string.retry),
            onAction = retry,
        )
        PlayRestoreOutcome.Failed -> MessageStep(
            message = stringResource(Res.string.error_billing_unavailable),
            actionLabel = stringResource(Res.string.retry),
            onAction = retry,
        )
    }
}
