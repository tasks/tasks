package org.tasks.billing

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

class PlaySubscriptionProvider(
    private val purchases: PlayPurchases,
    private val billing: PlayBilling,
    private val verifyTimeoutMillis: Long = VERIFY_TIMEOUT_MILLIS,
) : StoreSubscriptionProvider {
    private val logger = Logger.withTag("PlaySubscriptionProvider")

    @Volatile
    private var unrecoverable = false

    override val current: SubscriptionProvider.SubscriptionInfo?
        get() = purchases.state.value.subscription?.toSubscriptionInfo()

    override val subscription: Flow<SubscriptionProvider.SubscriptionInfo?> =
        purchases.subscription.map { it?.toSubscriptionInfo() }

    private val prices = ConcurrentHashMap<String, String>()

    override suspend fun getFormattedPrice(sku: String): String? =
        if (purchases.state.value.subscription?.sku != sku) null else prices[sku] ?: billing.formattedPrice(sku)?.also { prices[sku] = it }

    override suspend fun awaitVerification(): Boolean {
        purchases.load()
        if (purchases.hasPro || purchases.state.value.verified || unrecoverable) {
            return true
        }
        return withTimeoutOrNull(verifyTimeoutMillis) {
            try {
                billing.queryPurchases()
                true
            } catch (_: PlayBillingUnrecoverableException) {
                unrecoverable = true
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.w(e) { "Failed to verify Play purchases" }
                false
            }
        } ?: false
    }

    private fun PlayPurchase.toSubscriptionInfo() = SubscriptionProvider.SubscriptionInfo(
        sku = sku,
        isMonthly = isMonthly,
        isTasksSubscription = isTasksSubscription,
        purchaseToken = purchaseToken,
        provider = EntitlementProvider.PLAY,
    )

    companion object {
        private const val VERIFY_TIMEOUT_MILLIS = 10_000L
    }
}
