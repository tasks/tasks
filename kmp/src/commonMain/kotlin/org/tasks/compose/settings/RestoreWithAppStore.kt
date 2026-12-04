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
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import org.tasks.billing.AppStoreRestoreOutcome
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.error_billing_unavailable
import tasks.kmp.generated.resources.error_no_app_store_subscription
import tasks.kmp.generated.resources.purchases_restored
import tasks.kmp.generated.resources.retry

internal val AppStoreRestoreOutcomeSaver = jsonSaver<AppStoreRestoreOutcome?>(
    tag = "RestorePurchases",
    what = "App Store restore",
) { it }

@Composable
internal fun AppStoreTab(
    onRestore: suspend () -> AppStoreRestoreOutcome,
    onBack: () -> Unit,
    onCancel: () -> Unit,
    onResult: (AppStoreRestoreOutcome) -> Unit,
    onAbandoned: () -> Unit,
    onUpgrade: () -> Unit,
    successButtonText: String? = null,
) {
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var outcome by rememberSaveable(stateSaver = AppStoreRestoreOutcomeSaver) {
        mutableStateOf(null)
    }
    LaunchedEffect(attempt) {
        if (outcome != null) return@LaunchedEffect
        val result = try {
            onRestore()
        } catch (e: CancellationException) {
            onAbandoned()
            throw e
        }
        onResult(result)
        if (result == AppStoreRestoreOutcome.Cancelled) {
            onCancel()
        } else {
            outcome = result
        }
    }
    when (val current = outcome) {
        null, AppStoreRestoreOutcome.Cancelled -> CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        AppStoreRestoreOutcome.Restored -> SuccessContent(
            onBack = onBack,
            message = stringResource(Res.string.purchases_restored),
            buttonText = successButtonText,
        )
        AppStoreRestoreOutcome.NeedsUpgrade -> UpgradeStep(onUpgrade = onUpgrade)
        AppStoreRestoreOutcome.NothingToRestore -> MessageStep(
            message = stringResource(Res.string.error_no_app_store_subscription),
            actionLabel = stringResource(Res.string.retry),
            onAction = {
                outcome = null
                attempt++
            },
        )
        is AppStoreRestoreOutcome.Failed -> MessageStep(
            message = current.message?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.error_billing_unavailable),
            actionLabel = stringResource(Res.string.retry),
            onAction = {
                outcome = null
                attempt++
            },
        )
    }
}
