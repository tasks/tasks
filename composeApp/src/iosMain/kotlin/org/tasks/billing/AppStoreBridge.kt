package org.tasks.billing

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AppStoreBridgeProduct(
    val id: String,
    val displayPrice: String,
    val priceCents: Int,
    val currencyCode: String,
    val trialDays: Int,
)

class AppStoreBridgeTransaction(
    val productId: String,
    val originalTransactionId: String,
    val expiresAt: Long,
    val signedTransaction: String,
    val willAutoRenew: Boolean,
    val familyShared: Boolean,
    val renewsTo: String?,
)

enum class AppStoreBridgeStatus {
    SUCCESS,
    PENDING,
    CANCELLED,
    ERROR,
}

interface AppStoreBridge {
    fun fetchProducts(ids: List<String>, callback: (List<AppStoreBridgeProduct>?, String?) -> Unit)

    fun purchase(id: String, callback: (AppStoreBridgeStatus, AppStoreBridgeTransaction?, String?) -> Unit)

    fun currentEntitlements(callback: (List<AppStoreBridgeTransaction>?, String?) -> Unit)

    fun sync(callback: (AppStoreBridgeStatus, String?) -> Unit)

    fun listen(onUpdate: () -> Unit)
}

internal var installedAppStore: AppStoreBridge? = null
    private set

fun installAppStore(store: AppStoreBridge) {
    installedAppStore = store
}

internal class BridgedAppStoreClient(private val bridge: AppStoreBridge) : AppStoreClient {
    override suspend fun products(ids: List<String>): List<AppStoreProduct> =
        suspendCancellableCoroutine { cont ->
            bridge.fetchProducts(ids) { products, error ->
                if (products != null) {
                    cont.resume(products.map { it.toProduct() })
                } else {
                    cont.resumeWithException(AppStoreException(error))
                }
            }
        }

    override suspend fun purchase(productId: String): AppStorePurchaseResult =
        suspendCancellableCoroutine { cont ->
            bridge.purchase(productId) { status, transaction, error ->
                cont.resume(
                    when (status) {
                        AppStoreBridgeStatus.SUCCESS -> transaction
                            ?.let { AppStorePurchaseResult.Purchased(it.toTransaction()) }
                            ?: AppStorePurchaseResult.Failed(error)
                        AppStoreBridgeStatus.PENDING -> AppStorePurchaseResult.Pending
                        AppStoreBridgeStatus.CANCELLED -> AppStorePurchaseResult.Cancelled
                        AppStoreBridgeStatus.ERROR -> AppStorePurchaseResult.Failed(error)
                    }
                )
            }
        }

    override suspend fun currentEntitlements(): List<AppStoreTransaction> =
        suspendCancellableCoroutine { cont ->
            bridge.currentEntitlements { transactions, error ->
                if (transactions != null) {
                    cont.resume(transactions.map { it.toTransaction() })
                } else {
                    cont.resumeWithException(AppStoreException(error))
                }
            }
        }

    override suspend fun sync(): Boolean = suspendCancellableCoroutine { cont ->
        bridge.sync { status, error ->
            when (status) {
                AppStoreBridgeStatus.SUCCESS -> cont.resume(true)
                AppStoreBridgeStatus.CANCELLED -> cont.resume(false)
                else -> cont.resumeWithException(AppStoreException(error))
            }
        }
    }

    override fun listen(onUpdate: () -> Unit) = bridge.listen(onUpdate)

    private fun AppStoreBridgeProduct.toProduct() = AppStoreProduct(
        id = id,
        displayPrice = displayPrice,
        priceCents = priceCents,
        currency = currencyCode,
        trialDays = trialDays,
    )

    private fun AppStoreBridgeTransaction.toTransaction() = AppStoreTransaction(
        productId = productId,
        originalTransactionId = originalTransactionId,
        expiresAt = expiresAt,
        signedTransaction = signedTransaction,
        willAutoRenew = willAutoRenew,
        familyShared = familyShared,
        renewsTo = renewsTo,
    )
}
