package org.tasks.billing

import android.app.Activity

open class PlayBillingException(
    message: String,
    val debugMessage: String? = null,
) : IllegalStateException(message)

class PlayBillingUnrecoverableException(message: String, debugMessage: String? = null) :
    PlayBillingException(message, debugMessage)

class PlayBillingUnavailableException(message: String, debugMessage: String? = null) :
    PlayBillingException(message, debugMessage)

val Throwable.billingDebugMessage: String?
    get() = (this as? PlayBillingException)?.debugMessage?.takeIf { it.isNotBlank() }

fun interface PlayPurchaseVerifier {
    fun verify(purchase: PlayPurchase): Boolean
}

interface PlayBilling {
    suspend fun queryPurchases()

    suspend fun products(skus: List<String>): List<PlayProductInfo>

    suspend fun billingCountry(): String? = null

    suspend fun launchPurchaseFlow(
        activity: Activity,
        sku: String,
        subscription: Boolean = true,
        oldPurchaseToken: String? = null,
    )

    suspend fun acknowledge(purchase: PlayPurchase)

    suspend fun consume(purchase: PlayPurchase)

    suspend fun formattedPrice(sku: String): String? =
        products(listOf(sku)).firstOrNull()?.formattedPrice
}
