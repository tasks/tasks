package org.tasks.billing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Reporting
import org.tasks.analytics.logBillingFlow

private const val TAG = "AppStoreCheckout"

class AppStoreCheckoutViewModel(
    private val client: AppStoreClient,
    private val purchases: AppStorePurchases,
    private val reporting: Reporting,
    coveredBy: Flow<UnlockSource?> = flowOf(null),
    private val openSubscriptions: () -> Unit,
) : ViewModel() {
    data class ViewState(
        val catalog: BillingCatalog = BillingCatalog(),
        val loadingPrices: Boolean = true,
        val busySku: String? = null,
        val currentSku: String? = null,
        val currentCanceled: Boolean = false,
        val scheduledSku: String? = null,
        val loadingPlan: Boolean = true,
        val coveredBy: UnlockSource? = null,
        val failed: Boolean = false,
        val purchased: Boolean = false,
    ) {
        val coveredElsewhere: Boolean get() = coveredBy != null
    }

    private val _viewState = MutableStateFlow(ViewState())
    val viewState: StateFlow<ViewState> = _viewState.asStateFlow()

    init {
        viewModelScope.launch { loadCatalog() }
        viewModelScope.launch {
            purchases.refresh()
            _viewState.update { it.withPlan(purchases.owned).copy(loadingPlan = false) }
            purchases.ownedSubscription.collect { subscription ->
                _viewState.update { it.withPlan(subscription) }
            }
        }
        viewModelScope.launch {
            coveredBy.collect { source ->
                _viewState.update { it.copy(coveredBy = source) }
            }
        }
    }

    fun select(price: BillingOption) {
        val state = _viewState.value
        if (state.busySku != null) {
            return
        }
        if (price.sku == state.currentSku) {
            reporting.logBillingFlow(
                BillingProvider.APP_STORE,
                AnalyticsEvents.BillingFlow.SUBSCRIPTION_CENTER,
                sku = price.sku,
            )
            openSubscriptions()
            return
        }
        _viewState.update { it.copy(busySku = price.sku, failed = false) }
        reporting.logBillingFlow(
            BillingProvider.APP_STORE,
            AnalyticsEvents.BillingFlow.LAUNCHED,
            sku = price.sku,
        )
        viewModelScope.launch {
            try {
                when (val result = purchases.purchase(price.sku)) {
                    is AppStorePurchaseResult.Purchased -> completed(price, immediate = purchases.owned?.productId == price.sku)
                    AppStorePurchaseResult.Pending ->
                        reporting.logBillingFlow(
                            BillingProvider.APP_STORE,
                            AnalyticsEvents.BillingFlow.PENDING,
                            sku = price.sku,
                        )
                    AppStorePurchaseResult.Cancelled ->
                        reporting.logBillingFlow(
                            BillingProvider.APP_STORE,
                            AnalyticsEvents.BillingFlow.PURCHASE_FAILED,
                            sku = price.sku,
                            result = AnalyticsEvents.Checkout.USER_CANCELED,
                        )
                    is AppStorePurchaseResult.Failed -> {
                        reporting.logBillingFlow(
                            BillingProvider.APP_STORE,
                            AnalyticsEvents.BillingFlow.PURCHASE_FAILED,
                            sku = price.sku,
                            result = result.message ?: AnalyticsEvents.Checkout.FAILED,
                        )
                        _viewState.update { it.copy(failed = true) }
                    }
                }
            } finally {
                _viewState.update { it.copy(busySku = null) }
            }
        }
    }

    private fun completed(price: BillingOption, immediate: Boolean) {
        reporting.logBillingFlow(
            BillingProvider.APP_STORE,
            AnalyticsEvents.BillingFlow.PURCHASED,
            sku = price.sku,
            result = if (immediate) null else AnalyticsEvents.Checkout.SCHEDULED,
        )
        if (immediate) {
            _viewState.update { it.copy(purchased = true) }
        }
    }

    private fun ViewState.withPlan(subscription: AppStoreTransaction?) = copy(
        currentSku = subscription?.productId,
        currentCanceled = subscription?.willAutoRenew == false,
        scheduledSku = subscription?.takeIf { it.changesAtRenewal }?.renewsTo,
    )

    fun refreshPlan() {
        viewModelScope.launch { withContext(NonCancellable) { purchases.refresh(announce = true) } }
    }

    fun dismissError() {
        _viewState.update { it.copy(failed = false) }
    }

    fun purchaseHandled() {
        _viewState.update { it.copy(purchased = false) }
    }

    private suspend fun loadCatalog() {
        val catalog = try {
            BillingCatalog.from(client.products(SubscriptionSkus.STORE_CATALOG).map { it.toBillingOption() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e, TAG) { "Failed to load catalog" }
            reporting.logBillingFlow(
                BillingProvider.APP_STORE,
                AnalyticsEvents.BillingFlow.QUERY_SKUS_FAILED,
                result = e.message ?: AnalyticsEvents.Checkout.FAILED,
            )
            _viewState.update { it.copy(loadingPrices = false) }
            return
        }
        if (catalog.isEmpty) {
            reporting.logBillingFlow(
                BillingProvider.APP_STORE,
                AnalyticsEvents.BillingFlow.QUERY_SKUS_FAILED,
                result = AnalyticsEvents.Checkout.EMPTY_CATALOG,
            )
        }
        _viewState.update { it.copy(catalog = catalog, loadingPrices = false) }
    }
}
