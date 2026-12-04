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
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tasks.auth.HeldPurchaseClaim
import org.tasks.auth.PurchaseClaim
import org.tasks.caldav.AppleSubscriptionResult
import org.tasks.caldav.CaldavClientFactory
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.data.dao.CaldavDao
import org.tasks.preferences.TasksPreferences
import org.tasks.security.Encryption
import org.tasks.time.DateTimeUtils2

class AppStorePurchases(
    private val client: AppStoreClient,
    private val tasksPreferences: TasksPreferences,
    private val encryption: Encryption,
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
        caldavDao = caldavDao,
        clientFactory = clientFactory,
        accountData = accountData,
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

    val owned: AppStoreTransaction? get() = _state.value.claimable(now())

    val subscription: Flow<AppStoreTransaction?> = watch { subscription(it) }

    val ownedSubscription: Flow<AppStoreTransaction?> = watch { claimable(it) }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun watch(select: State.(Long) -> AppStoreTransaction?): Flow<AppStoreTransaction?> = _state
        .transformLatest { state ->
            while (true) {
                emit(state.select(now()))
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
                    refresh()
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
            update(announce = true) { previous ->
                val entitlements = try {
                    client.currentEntitlements()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.e(e) { "Failed to read current entitlements after purchasing $productId" }
                    return@update previous.copy(
                        transactions = previous.transactions
                            .filterNot { it.originalTransactionId == bought.originalTransactionId } + bought,
                    )
                }
                val known = entitlements.any { it.originalTransactionId == bought.originalTransactionId }
                State(if (known) entitlements else entitlements + bought, verified = true)
            }
        }
        result
    }

    suspend fun restore(requireCloud: Boolean = true): AppStoreRestoreOutcome {
        try {
            if (!client.sync()) {
                return AppStoreRestoreOutcome.Cancelled
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.w(e) { "App Store sync failed" }
            return AppStoreRestoreOutcome.Failed(e.message)
        }
        if (!refresh()) {
            return AppStoreRestoreOutcome.Failed(null)
        }
        val subscription = _state.value.subscription(now()) ?: return AppStoreRestoreOutcome.NothingToRestore
        return if (requireCloud && !subscription.grantsCloud) {
            AppStoreRestoreOutcome.NeedsUpgrade
        } else {
            AppStoreRestoreOutcome.Restored
        }
    }

    override suspend fun claimForPaymentRequired(): PaymentRequiredOutcome {
        refresh()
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
        val (updated, added) = mutations.withLock {
            readStore()
            val previous = _state.value
            val updated = next(previous) ?: return false
            _state.value = updated
            persist(updated.transactions)
            updated to updated.transactions.filter { it.isNewTo(previous.transactions) }
        }
        val target = updated.claimable(now())
        if (announce && target != null && target in added) {
            logger.i { "Subscribed to ${target.productId}" }
            try {
                onSubscribed(target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Failed to handle the new subscription" }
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
            val decrypted = encryption.decrypt(stored)
                ?: return logger.e { "Ignoring stored transactions that cannot be decrypted" }
            _state.value = State(json.decodeFromString(SERIALIZER, decrypted))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Ignoring unreadable stored transactions" }
        }
    }

    private suspend fun persist(transactions: List<AppStoreTransaction>) {
        try {
            val encrypted = encryption.encrypt(json.encodeToString(SERIALIZER, transactions))
                ?: return logger.e { "Failed to encrypt transactions, not storing them" }
            tasksPreferences.set(TasksPreferences.appStoreTransactions, encrypted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Failed to store transactions" }
        }
    }

    private fun AppStoreTransaction.receipt() = ClaimReceipt(
        token = signedTransaction,
        covers = true,
        cloud = grantsCloud,
    )

    companion object {
        private const val TAG = "AppStorePurchases"

        private val SERIALIZER = ListSerializer(AppStoreTransaction.serializer())

        private val PRECEDENCE =
            compareByDescending<AppStoreTransaction> { it.grantsCloud }
                .thenByDescending { !it.familyShared }
                .thenByDescending { SubscriptionSkus.subscriptionPrice(it.productId) ?: 0 }
                .thenByDescending { it.expiresAt }

        private fun AppStoreTransaction.isNewTo(previous: List<AppStoreTransaction>): Boolean {
            val earlier = previous.filter { it.originalTransactionId == originalTransactionId }
            return earlier.isEmpty() || (isTasksSubscription && earlier.none { it.isTasksSubscription })
        }
    }
}

@Serializable
sealed interface AppStoreRestoreOutcome {
    @Serializable
    data object Restored : AppStoreRestoreOutcome

    @Serializable
    data object NothingToRestore : AppStoreRestoreOutcome

    @Serializable
    data object NeedsUpgrade : AppStoreRestoreOutcome

    @Serializable
    data object Cancelled : AppStoreRestoreOutcome

    @Serializable
    data class Failed(val message: String?) : AppStoreRestoreOutcome
}
