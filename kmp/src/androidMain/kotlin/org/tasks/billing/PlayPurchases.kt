package org.tasks.billing

import co.touchlab.kermit.Logger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.tasks.time.DateTimeUtils2
import kotlin.time.Duration.Companion.days

class PlayPurchases(
    private val store: PlayPurchaseStore,
    private val verifier: PlayPurchaseVerifier,
    private val now: () -> Long = DateTimeUtils2::currentTimeMillis,
) {
    private val logger = Logger.withTag("PlayPurchases")

    data class State(
        val purchases: Map<String, PlayPurchase> = emptyMap(),
        val emptySince: Long = 0L,
        val verified: Boolean = false,
    ) {
        val subscription: PlayPurchase? = purchases.values
            .filter { it.isProSubscription }
            .minWithOrNull(PRECEDENCE)

        val hasPro: Boolean = subscription != null || purchases.containsKey(PlayPurchase.SKU_VIP)

        val purchasedThemes: Boolean = hasPro || purchases.containsKey(PlayPurchase.SKU_THEMES)

        val isInGracePeriod: Boolean = purchases.isNotEmpty() && emptySince > 0L
    }

    private val mutations = Mutex()

    private var storeRead = false

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val updates: Flow<Unit> = _state.map { }

    val subscription: Flow<PlayPurchase?> =
        _state.map { it.subscription }.distinctUntilChanged()

    val hasPro: Boolean get() = _state.value.hasPro

    val purchasedThemes: Boolean get() = _state.value.purchasedThemes

    val isInGracePeriod: Boolean get() = _state.value.isInGracePeriod

    val needingAcknowledgement: List<PlayPurchase>
        get() = _state.value.purchases.values.filter { it.needsAcknowledgement }

    fun get(sku: String): PlayPurchase? = _state.value.purchases[sku]

    suspend fun load() = mutations.withLock {
        if (storeRead) {
            return@withLock
        }
        loadFromStore()
    }

    suspend fun replaceAll(
        items: List<PlayPurchase>,
        forceClear: Boolean = false,
    ) = mutations.withLock {
        val verified = items.verified()
        val hasVerifiedPro = verified.values.any { it.grantsPro }
        if (!hasVerifiedPro && !forceClear && !storeRead) {
            loadFromStore()
        }
        val retained = when {
            forceClear || hasVerifiedPro -> emptyMap()
            verified.isEmpty() -> _state.value.purchases
            else -> _state.value.purchases.filterValues { it.grantsPro }
        }
        if (retained.isNotEmpty()) {
            val currentTime = now()
            val emptySince = _state.value.emptySince
            when {
                emptySince == 0L || emptySince > currentTime -> {
                    logger.w { "Missing Play purchases; keeping cached purchases during grace period" }
                    val merged = retained + verified
                    val persistPurchases = merged != _state.value.purchases
                    _state.value = State(purchases = merged, emptySince = currentTime, verified = true)
                    if (persistPurchases) {
                        store.save(merged.values.toList())
                    }
                    store.saveEmptySince(currentTime)
                }
                currentTime - emptySince >= GRACE_PERIOD_MILLIS -> {
                    logger.w { "Purchase grace period expired; clearing cached purchases" }
                    update(verified, verified = true)
                }
                else -> {
                    logger.w { "Missing Play purchases; within grace period" }
                    val merged = retained + verified
                    val persistPurchases = merged != _state.value.purchases
                    _state.value = _state.value.copy(purchases = merged, verified = true)
                    if (persistPurchases) {
                        store.save(merged.values.toList())
                    }
                }
            }
        } else {
            update(verified, verified = true)
        }
    }

    suspend fun add(items: List<PlayPurchase>): List<PlayPurchase> = mutations.withLock {
        val verified = items.verified()
        if (verified.isEmpty()) {
            return@withLock emptyList()
        }
        update(_state.value.purchases + verified, verified = _state.value.verified)
        verified.values.toList()
    }

    private suspend fun loadFromStore() {
        storeRead = true
        val loaded = store.load().verified()
        val emptySince = if (loaded.isNotEmpty()) store.loadEmptySince() else 0L
        _state.value = State(loaded, emptySince)
    }

    private suspend fun update(purchases: Map<String, PlayPurchase>, verified: Boolean) {
        val clearEmptySince = !storeRead || _state.value.emptySince != 0L
        storeRead = true
        _state.value = State(purchases = purchases, verified = verified)
        store.save(purchases.values.toList())
        if (clearEmptySince) {
            store.saveEmptySince(0L)
        }
    }

    private fun List<PlayPurchase>.verified(): Map<String, PlayPurchase> =
        filter { verifier.verify(it) }
            .also { verified ->
                if (verified.size != size) {
                    logger.w { "Discarded ${size - verified.size} unverified purchase(s)" }
                }
            }
            .associateBy { it.sku }

    companion object {
        internal val GRACE_PERIOD_MILLIS = 7.days.inWholeMilliseconds

        private val PlayPurchase.grantsPro: Boolean
            get() = isProSubscription || sku == PlayPurchase.SKU_VIP

        private val PRECEDENCE = compareByDescending<PlayPurchase> { it.isMonthly }
            .thenBy { it.isCanceled }
            .thenByDescending { it.subscriptionPrice ?: 0 }
    }
}
