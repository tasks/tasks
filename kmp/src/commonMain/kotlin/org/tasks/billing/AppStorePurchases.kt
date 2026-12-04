package org.tasks.billing

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tasks.auth.HeldPurchaseClaim
import org.tasks.auth.PurchaseClaim
import org.tasks.caldav.AppleSubscriptionResult
import org.tasks.caldav.CaldavClientFactory
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.caldav.TasksAccountResponse
import org.tasks.data.dao.CaldavDao
import org.tasks.preferences.TasksPreferences
import org.tasks.time.DateTimeUtils2

class AppStorePurchases(
    private val client: AppStoreClient,
    private val tasksPreferences: TasksPreferences,
    private val json: Json,
    private val caldavDao: CaldavDao,
    private val clientFactory: CaldavClientFactory,
    private val accountData: TasksAccountDataRepository? = null,
    private val onSubscribed: suspend (AppStoreTransaction) -> Unit = {},
    private val now: () -> Long = DateTimeUtils2::currentTimeMillis,
) : PurchaseClaim, PaymentRequiredClaim {
    private val logger = Logger.withTag(TAG)

    data class State(
        val transactions: List<AppStoreTransaction> = emptyList(),
        val verified: Boolean = false,
    ) {
        fun subscription(now: Long): AppStoreTransaction? = live(now).minWithOrNull(PRECEDENCE)

        fun claimable(now: Long): AppStoreTransaction? =
            live(now).filterNot { it.familyShared }.minWithOrNull(PRECEDENCE)

        fun nextExpiry(now: Long): Long? = if (verified) {
            null
        } else {
            live(now).map { it.expiresAt }.filter { it > now }.minOrNull()
        }

        private fun live(now: Long) =
            transactions.filter { it.isProSubscription && (verified || !it.expired(now)) }
    }

    private val mutations = Mutex()
    private var storeRead = false
    private val claimer = TasksAccountClaimer(
        tag = TAG,
        provider = TasksAccountResponse.PROVIDER_APPLE,
        caldavDao = caldavDao,
        clientFactory = clientFactory,
        accountData = accountData,
        alreadyHeld = { it.hasAppleSubscription },
        send = { client, signedTransaction -> client.claimAppleSubscription(signedTransaction) },
        failed = AppleSubscriptionResult.Failed,
        outcome = { result ->
            when (result) {
                AppleSubscriptionResult.Claimed -> ClaimOutcome.Claimed
                is AppleSubscriptionResult.TokenInUse -> ClaimOutcome.InUse(result.existingAccount)
                AppleSubscriptionResult.Unauthorized -> ClaimOutcome.Unauthorized
                else -> ClaimOutcome.Other
            }
        },
    )
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val current: AppStoreTransaction? get() = _state.value.subscription(now())

    @OptIn(ExperimentalCoroutinesApi::class)
    val subscription: Flow<AppStoreTransaction?> = _state
        .transformLatest { state ->
            while (true) {
                emit(state.subscription(now()))
                val next = state.nextExpiry(now()) ?: break
                delay(next - now())
            }
        }
        .distinctUntilChanged()

    fun start(scope: CoroutineScope) {
        scope.launch {
            load()
            client.listen {
                scope.launch {
                    logger.d { "Transaction update" }
                    refresh(announce = true)
                }
            }
            refresh()
        }
    }

    suspend fun load() = mutations.withLock { readStore() }

    suspend fun refresh(announce: Boolean = false): Boolean = update(announce) {
        val entitlements = try {
            client.currentEntitlements()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Failed to read current entitlements" }
            return@update null
        }
        logger.d { "Current entitlements: $entitlements" }
        State(entitlements, verified = true)
    }

    suspend fun purchase(productId: String): AppStorePurchaseResult = withContext(NonCancellable) {
        val result = try {
            client.purchase(productId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Purchase of $productId failed" }
            AppStorePurchaseResult.Failed(e.message)
        }
        logger.i { "Purchase of $productId: $result" }
        if (result is AppStorePurchaseResult.Purchased) {
            val bought = result.transaction
            update(announce = true) {
                val entitlements = try {
                    client.currentEntitlements()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.e(e) { "Failed to read current entitlements after purchasing $productId" }
                    return@update null
                }
                val known = entitlements.any { it.originalTransactionId == bought.originalTransactionId }
                State(if (known) entitlements else entitlements + bought, verified = true)
            }
        }
        result
    }

    fun claimOnSignIn(scope: CoroutineScope) {
        claimer.watch(scope) {
            load()
            _state.value.claimable(now())?.receipt()
        }
    }

    override suspend fun claimForPaymentRequired(): PaymentRequiredOutcome {
        load()
        val subscription = _state.value.claimable(now()) ?: return PaymentRequiredOutcome.NotClaimed
        return claimer.claimForPaymentRequired(subscription.receipt())
    }

    override suspend fun claimHeldPurchase(username: String, token: String): HeldPurchaseClaim {
        load()
        val subscription = _state.value.claimable(now()) ?: return HeldPurchaseClaim.NotClaimed
        return claimer.claimHeld(username, token, subscription.receipt())
    }

    private suspend inline fun update(
        announce: Boolean,
        crossinline next: suspend (State) -> State?,
    ): Boolean {
        val added = mutations.withLock {
            readStore()
            val previous = _state.value
            val updated = next(previous) ?: return false
            _state.value = updated
            persist(updated.transactions)
            updated.transactions.filter { new -> previous.transactions.none { it.sameSubscription(new) } }
        }
        val target = _state.value.claimable(now())
        val claimed = when {
            target == null || added.none { it.sameSubscription(target) } -> null
            announce -> claimer.claim(target.receipt())
            else -> claimer.claimIfMissing(target.receipt())
        }
        val subscription = _state.value.subscription(now())
        if (announce && subscription != null && added.any { it.sameSubscription(subscription) }) {
            logger.i { "Subscribed to ${subscription.productId}" }
            if (claimed is AppleSubscriptionResult.TokenInUse || claimed == AppleSubscriptionResult.Unauthorized) {
                logger.i { "Not announcing a subscription that cannot fund this account: $claimed" }
            } else {
                try {
                    onSubscribed(subscription)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.e(e) { "Failed to handle the new subscription" }
                }
            }
        }
        return true
    }

    private suspend fun readStore() {
        if (storeRead) {
            return
        }
        storeRead = true
        val stored = try {
            tasksPreferences.get(TasksPreferences.appStoreTransactions, "")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Failed to read stored transactions" }
            return
        }
        if (stored.isBlank()) {
            return
        }
        try {
            _state.value = State(json.decodeFromString(SERIALIZER, stored))
        } catch (e: Exception) {
            logger.e(e) { "Ignoring unreadable stored transactions" }
        }
    }

    private suspend fun persist(transactions: List<AppStoreTransaction>) {
        try {
            tasksPreferences.set(
                TasksPreferences.appStoreTransactions,
                json.encodeToString(SERIALIZER, transactions),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Failed to store transactions" }
        }
    }

    private fun AppStoreTransaction.receipt() = ClaimReceipt(
        token = signedTransaction,
        covers = true,
        cloud = isTasksSubscription,
    )

    companion object {
        private const val TAG = "AppStorePurchases"

        private val SERIALIZER = ListSerializer(AppStoreTransaction.serializer())

        private val PRECEDENCE =
            compareByDescending<AppStoreTransaction> { it.isTasksSubscription }
                .thenByDescending { !it.familyShared }
                .thenByDescending { SubscriptionSkus.subscriptionPrice(it.productId) ?: 0 }
                .thenByDescending { it.expiresAt }

        private fun AppStoreTransaction.sameSubscription(other: AppStoreTransaction) =
            originalTransactionId == other.originalTransactionId && productId == other.productId
    }
}

val TasksAccountResponse.hasAppleSubscription: Boolean
    get() = subscriptions.any { it.provider == TasksAccountResponse.PROVIDER_APPLE } ||
        subscription?.provider == TasksAccountResponse.PROVIDER_APPLE
