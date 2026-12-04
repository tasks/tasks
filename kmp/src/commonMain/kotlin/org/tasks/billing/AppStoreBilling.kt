package org.tasks.billing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.jetbrains.compose.resources.stringResource
import org.tasks.compose.pricing.StoreBilling
import org.tasks.compose.settings.MessageDialog
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.error_billing_unavailable

fun AppStoreCheckoutViewModel.ViewState.toStoreBilling(
    suggestedPrice: Int?,
    onSelect: (BillingOption) -> Unit,
): StoreBilling = StoreBilling(
    catalog = catalog,
    loadingPrices = loadingPrices,
    busySku = busySku,
    currentSku = currentSku,
    sellsCurrentSku = currentCanceled || scheduledSku != null,
    loadingPlan = loadingPlan,
    scheduledSku = scheduledSku,
    suggestedPrice = suggestedPrice,
    knownCustomer = false,
    coveredElsewhere = coveredElsewhere,
    coveredBy = coveredBy,
    onSelect = onSelect,
)

@Composable
fun appStoreBilling(
    viewModel: AppStoreCheckoutViewModel,
    suggestedPrice: Int?,
    onPurchased: () -> Unit,
): StoreBilling {
    val state by viewModel.viewState.collectAsState()
    val purchased by rememberUpdatedState(onPurchased)
    var away by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { away = true }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (away) {
            away = false
            viewModel.refreshPlan()
        }
    }
    LaunchedEffect(state.purchased) {
        if (state.purchased) {
            viewModel.purchaseHandled()
            purchased()
        }
    }
    if (state.failed) {
        MessageDialog(
            message = stringResource(Res.string.error_billing_unavailable),
            onDismiss = { viewModel.dismissError() },
        )
    }
    return state.toStoreBilling(suggestedPrice = suggestedPrice, onSelect = viewModel::select)
}
