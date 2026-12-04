package org.tasks.billing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

class AppStoreSubscriptionProvider(
    private val purchases: AppStorePurchases,
    private val client: AppStoreClient,
    private val verifyTimeoutMillis: Long = VERIFY_TIMEOUT_MILLIS,
) : StoreSubscriptionProvider {
    private val prices = MutableStateFlow<Map<String, String>>(emptyMap())

    override val current: SubscriptionProvider.SubscriptionInfo?
        get() = purchases.current?.toSubscriptionInfo()

    override val subscription: Flow<SubscriptionProvider.SubscriptionInfo?> =
        purchases.subscription.map { it?.toSubscriptionInfo() }

    override suspend fun getFormattedPrice(sku: String): String? =
        if (purchases.owned?.productId != sku) null else prices.value[sku]
            ?: client.products(listOf(sku)).firstOrNull()?.displayPrice
                ?.also { price -> prices.update { it + (sku to price) } }

    override suspend fun awaitVerification(): Boolean {
        purchases.load()
        if (purchases.current != null || purchases.state.value.verified) {
            return true
        }
        return withTimeoutOrNull(verifyTimeoutMillis) { purchases.refresh() } ?: false
    }

    private fun AppStoreTransaction.toSubscriptionInfo() = SubscriptionProvider.SubscriptionInfo(
        sku = productId,
        isMonthly = SubscriptionSkus.isMonthly(productId),
        isTasksSubscription = grantsCloud,
        provider = EntitlementProvider.APP_STORE,
        familyShared = familyShared,
    )

    companion object {
        private const val VERIFY_TIMEOUT_MILLIS = 10_000L
    }
}
