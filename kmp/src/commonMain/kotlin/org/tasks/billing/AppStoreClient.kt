package org.tasks.billing

import kotlinx.serialization.Serializable
import org.tasks.kmp.formatCurrency

data class AppStoreProduct(
    val id: String,
    val displayPrice: String,
    val priceCents: Int,
    val currency: String,
    val trialDays: Int = 0,
) {
    fun toBillingOption() = BillingOption(
        priceId = id,
        sku = id,
        amountCents = priceCents,
        currency = currency,
        interval = if (SubscriptionSkus.isMonthly(id)) {
            BillingOption.INTERVAL_MONTH
        } else {
            BillingOption.INTERVAL_YEAR
        },
        entitles = SubscriptionSkus.isTasksSubscription(id),
        trialDays = trialDays,
        formatted = displayPrice.takeIf { it.isNotBlank() },
        formattedMonthly = if (SubscriptionSkus.isMonthly(id)) {
            null
        } else {
            formatCurrency(
                unscaled = ((priceCents + BillingOption.MONTHS_PER_YEAR - 1) / BillingOption.MONTHS_PER_YEAR).toLong(),
                scale = 2,
                currencyCode = currency,
                roundUp = true,
                languageTag = null,
            )
        },
    )
}

@Serializable
data class AppStoreTransaction(
    val productId: String,
    val originalTransactionId: String,
    val expiresAt: Long,
    val signedTransaction: String,
    val willAutoRenew: Boolean = true,
    val familyShared: Boolean = false,
    val renewsTo: String? = null,
) {
    val changesAtRenewal: Boolean get() = willAutoRenew && renewsTo != null && renewsTo != productId

    val isProSubscription: Boolean get() = SubscriptionSkus.isProSubscription(productId)

    val isTasksSubscription: Boolean get() = SubscriptionSkus.isTasksSubscription(productId)

    val grantsCloud: Boolean get() = isTasksSubscription && !familyShared

    fun expired(now: Long): Boolean = expiresAt in 1..now

    override fun toString(): String =
        "AppStoreTransaction(productId=$productId, originalTransactionId=$originalTransactionId, " +
            "expiresAt=$expiresAt, willAutoRenew=$willAutoRenew, familyShared=$familyShared, renewsTo=$renewsTo)"
}

sealed interface AppStorePurchaseResult {
    data class Purchased(val transaction: AppStoreTransaction) : AppStorePurchaseResult

    data object Pending : AppStorePurchaseResult

    data object Cancelled : AppStorePurchaseResult

    data class Failed(val message: String?) : AppStorePurchaseResult
}

class AppStoreException(message: String?) : Exception(message)

interface AppStoreClient {
    suspend fun products(ids: List<String>): List<AppStoreProduct>

    suspend fun purchase(productId: String): AppStorePurchaseResult

    suspend fun currentEntitlements(): List<AppStoreTransaction>

    suspend fun sync(): Boolean

    fun listen(onUpdate: () -> Unit)
}
