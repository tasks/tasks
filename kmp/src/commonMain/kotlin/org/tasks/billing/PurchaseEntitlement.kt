package org.tasks.billing

import co.touchlab.kermit.Logger
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.tasks.auth.TasksServerEnvironment
import org.tasks.caldav.TasksAccountResponse
import org.tasks.http.KtorClientFactory
import org.tasks.http.jsonBody
import org.tasks.http.withClient
import okio.Path.Companion.toPath
import org.tasks.security.EncryptedStore
import org.tasks.security.Encryption
import org.tasks.security.WriteResult
import org.tasks.security.rawEcdsaToDer
import org.tasks.security.verifyEs256
import org.tasks.sync.SyncAdapters
import org.tasks.sync.SyncSource
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import kotlin.io.encoding.Base64

class PurchaseEntitlement(
    dataDir: String,
    encryption: Encryption,
    private val httpClientFactory: KtorClientFactory,
    private val serverEnvironment: TasksServerEnvironment,
    private val scope: CoroutineScope,
    private val json: Json,
    private val syncAdapters: () -> SyncAdapters,
    private val publicKeyBase64: String = TASKS_PUBLIC_KEY,
    private val refreshCallTimeoutMillis: Long = REFRESH_CALL_TIMEOUT_MILLIS,
    private val lapsedRetryIntervalSeconds: Long = LAPSED_RETRY_INTERVAL_SECONDS,
    private val readyTimeoutMillis: Long = READY_TIMEOUT_MILLIS,
) {
    private val storage = EncryptedStore("$dataDir/$FILE_NAME".toPath(), encryption)
    private val logger = Logger.withTag("PurchaseEntitlement")
    private val checkLock = Mutex()
    private var refreshJob: Job? = null

    private var lastRefreshAttempt = 0L

    private var lapsedReceipt: String? = null

    private val _hasPro = MutableStateFlow(false)
    val hasPro: StateFlow<Boolean> = _hasPro.asStateFlow()

    private val _sku = MutableStateFlow<String?>(null)
    val sku: StateFlow<String?> = _sku.asStateFlow()

    private val _formattedPrice = MutableStateFlow<String?>(null)
    val formattedPrice: StateFlow<String?> = _formattedPrice.asStateFlow()

    private val _terms = MutableStateFlow<PurchaseTerms?>(null)
    val terms: StateFlow<PurchaseTerms?> = _terms.asStateFlow()

    private val _provider = MutableStateFlow<EntitlementProvider?>(null)
    val provider: StateFlow<EntitlementProvider?> = _provider.asStateFlow()

    val coveredBy: Flow<EntitlementProvider?> =
        combine(_hasPro, _provider) { hasPro, provider -> provider.takeIf { hasPro } }

    private val publicKey by lazy { Base64.Default.decode(publicKeyBase64) }

    data class HeldReceipt(
        val jwt: String,
        val provider: EntitlementProvider,
        val covers: Boolean,
        val sku: String? = null,
    )

    @Serializable
    data class StoredEntitlement(
        val jwt: String,
        val refreshToken: String,
        val sku: String? = null,
        val formattedPrice: String? = null,
        val provider: EntitlementProvider,
        val terms: PurchaseTerms? = null,
    )

    @Serializable
    private data class JwtPayload(
        val exp: Long? = null,
    )

    @Serializable
    private data class RefreshRequest(
        val refresh_token: String,
    )

    @Serializable
    private data class CheckRequest(
        val purchase_jwt: String,
    )

    @Serializable
    private data class CheckResponse(
        val provider: String? = null,
        val sku: String? = null,
        val formatted_price: String? = null,
        val status: String? = null,
        val trial_end: Long? = null,
        val expires: Long? = null,
        val cancel_at_period_end: Boolean = false,
        val credit_cents: Int? = null,
        val credit_currency: String? = null,
    )

    @Serializable
    private data class RefreshResponse(
        val jwt: String? = null,
        val refresh_token: String? = null,
        val sku: String? = null,
        val formatted_price: String? = null,
    )

    private sealed interface LoadResult {
        data class Loaded(val entitlement: StoredEntitlement) : LoadResult

        object Missing : LoadResult

        object KeyUnavailable : LoadResult
    }

    enum class StoreResult { REJECTED, ENCRYPT_FAILED, WRITE_FAILED, STORED }

    private enum class RefreshOutcome { RENEWED, LAPSED, UNANSWERED }

    private sealed interface RefreshResult {
        data class Success(
            val jwt: String,
            val refreshToken: String,
            val sku: String?,
            val formattedPrice: String?,
        ) : RefreshResult

        object Revoked : RefreshResult

        object Failed : RefreshResult
    }

    companion object {
        const val FILE_NAME = "entitlement.json"

        private const val TASKS_PUBLIC_KEY =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE1ZGBhWUqfRRg78YGyVchzC0y9Ugh" +
            "SXVw/oVv5itVIzZHovcXs8di7X7zeDfNYlHv+nHaGExFI7y6QxjJ/+NasQ=="
        private const val REFRESH_LEAD_SECONDS = 24 * 60 * 60L
        private const val GRACE_PERIOD_SECONDS = 7 * 24 * 60 * 60L
        private const val PROVIDER_STRIPE = "stripe"
        private const val PROVIDER_PLAY = "play"
        private const val RETRY_INTERVAL_SECONDS = 15 * 60L
        private const val LAPSED_RETRY_INTERVAL_SECONDS = 24 * 60 * 60L
        private const val READY_TIMEOUT_MILLIS = 30_000L
        private const val REFRESH_CALL_TIMEOUT_MILLIS = 20_000L

        private val base64Url =
            Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)
    }

    suspend fun getJwt(): String? = (load() as? LoadResult.Loaded)?.entitlement?.jwt

    suspend fun heldReceipt(): HeldReceipt? {
        val stored = (load() as? LoadResult.Loaded)?.entitlement ?: return null
        val exp = parsePayload(stored.jwt)?.exp
        return HeldReceipt(
            jwt = stored.jwt,
            provider = stored.provider,
            covers = stored.jwt != lapsedReceipt &&
                exp != null &&
                currentTimeMillis() / 1000 < exp + GRACE_PERIOD_SECONDS,
            sku = stored.sku,
        )
    }

    fun initialize() = scope.launch { checkLock.withLock { check() } }

    suspend fun restore(): Boolean = checkLock.withLock { check(refresh = false) }

    suspend fun checkTier(): Boolean = checkLock.withLock {
        val stored = (load() as? LoadResult.Loaded)?.entitlement ?: return@withLock false
        val checked = callCheck(stored) ?: return@withLock false
        val provider = checked.provider.toProvider() ?: stored.provider
        val terms = checked.terms(provider)
        val tierMoved = checked.sku != stored.sku ||
            checked.formatted_price != stored.formattedPrice
        logger.i {
            "Check says ${checked.sku} from $provider, status=${terms?.status}, " +
                "trialEnd=${terms?.trialEnd}, credit=${terms?.creditCents}"
        }
        if (!tierMoved && terms == stored.terms && provider == stored.provider) {
            return@withLock false
        }
        val updated = stored.copy(
            sku = checked.sku,
            formattedPrice = checked.formatted_price,
            provider = provider,
            terms = terms,
        )
        if (storage.write(json.encodeToString(StoredEntitlement.serializer(), updated)) !=
            WriteResult.WRITTEN
        ) {
            logger.e { "Failed to persist the check, it will read stale after a restart" }
        }
        _sku.value = updated.sku
        _formattedPrice.value = updated.formattedPrice
        _provider.value = updated.provider
        _terms.value = updated.terms
        if (stored.jwt == lapsedReceipt) {
            logger.i { "Locked on a receipt the check has news about, spending the refresh token" }
            attemptRefresh(updated)
        }
        tierMoved
    }

    private fun String?.toProvider(): EntitlementProvider? = when (this) {
        PROVIDER_STRIPE -> EntitlementProvider.STRIPE
        PROVIDER_PLAY -> EntitlementProvider.PLAY
        TasksAccountResponse.PROVIDER_APPLE -> EntitlementProvider.APP_STORE
        else -> null
    }

    private fun CheckResponse.terms(provider: EntitlementProvider): PurchaseTerms? {
        if (provider != EntitlementProvider.STRIPE) {
            return null
        }
        return PurchaseTerms(
            status = status,
            trialEnd = trial_end,
            expires = expires,
            cancelAtPeriodEnd = cancel_at_period_end,
            creditCents = credit_cents,
            creditCurrency = credit_currency,
        ).orNull()
    }

    suspend fun awaitReady(): Boolean {
        val answered = withTimeoutOrNull(readyTimeoutMillis) { checkLock.withLock { check() } }
        if (answered == null) {
            logger.e { "Timed out checking entitlement" }
            return false
        }
        return answered
    }

    private suspend fun check(refresh: Boolean = true): Boolean {
        if (_hasPro.value) return true
        val stored = when (val result = load()) {
            is LoadResult.Loaded -> result.entitlement
            LoadResult.KeyUnavailable -> return false
            LoadResult.Missing -> return true
        }
        if (!verifySignature(stored.jwt)) {
            logger.e { "Stored entitlement failed signature verification, ignoring it" }
            return true
        }
        val exp = parsePayload(stored.jwt)?.exp
        if (exp == null) {
            logger.e { "Stored entitlement has no expiration, ignoring it" }
            return true
        }
        _sku.value = stored.sku
        _formattedPrice.value = stored.formattedPrice
        _terms.value = stored.terms
        _provider.value = stored.provider
        val now = currentTimeMillis() / 1000
        if (now < exp + GRACE_PERIOD_SECONDS) {
            _hasPro.value = true
            scheduleRefresh(stored, exp)
            return true
        }
        if (stored.jwt == lapsedReceipt) {
            return true
        }
        if (!refresh) {
            return false
        }
        if (now < lastRefreshAttempt + RETRY_INTERVAL_SECONDS) {
            logger.e { "Grace period exceeded and refresh failed, syncing without pro" }
            return false
        }
        val outcome = attemptRefresh(stored)
        if (outcome == RefreshOutcome.LAPSED) {
            scheduleRefresh(stored, exp, interval = lapsedRetryIntervalSeconds)
        }
        return outcome != RefreshOutcome.UNANSWERED
    }

    suspend fun retryRefresh(): Boolean = checkLock.withLock {
        val stored = (load() as? LoadResult.Loaded)?.entitlement ?: return@withLock false
        attemptRefresh(stored) == RefreshOutcome.RENEWED
    }

    suspend fun storeEntitlement(
        jwt: String,
        refreshToken: String?,
        sku: String? = null,
        formattedPrice: String? = null,
        provider: EntitlementProvider,
        terms: PurchaseTerms? = null,
        covered: Boolean = true,
    ): StoreResult = checkLock.withLock {
        if (provider != EntitlementProvider.STRIPE &&
            _hasPro.value &&
            _provider.value == EntitlementProvider.STRIPE
        ) {
            logger.i { "Keeping the card subscription over $provider" }
            return@withLock StoreResult.STORED
        }
        val token = refreshToken
            ?: (load() as? LoadResult.Loaded)?.entitlement?.refreshToken
            ?: run {
                logger.e { "A receipt that carries no refresh token needs one already stored" }
                return@withLock StoreResult.REJECTED
            }
        grantEntitlement(
            jwt = jwt,
            refreshToken = token,
            sku = sku,
            formattedPrice = formattedPrice,
            provider = provider,
            terms = terms,
            covered = covered,
        )
    }

    private suspend fun grantEntitlement(
        jwt: String,
        refreshToken: String,
        sku: String?,
        formattedPrice: String?,
        provider: EntitlementProvider,
        terms: PurchaseTerms? = null,
        covered: Boolean = true,
    ): StoreResult {
        if (!verifySignature(jwt)) {
            logger.e { "Refusing to store entitlement that failed signature verification" }
            return StoreResult.REJECTED
        }
        val payload = parsePayload(jwt)
        if (payload == null) {
            logger.e { "Refusing to store entitlement with an unreadable payload" }
            return StoreResult.REJECTED
        }
        val exp = payload.exp
        if (covered && exp == null) {
            logger.e { "Refusing pro on a receipt with no expiration, keeping it" }
        }
        val unlocks = covered && exp != null
        val entitlement =
            StoredEntitlement(jwt, refreshToken, sku, formattedPrice, provider, terms)
        when (storage.write(json.encodeToString(StoredEntitlement.serializer(), entitlement))) {
            WriteResult.ENCRYPT_FAILED -> {
                logger.e { "Refusing pro on a receipt we could not encrypt" }
                return StoreResult.ENCRYPT_FAILED
            }
            WriteResult.WRITE_FAILED -> {
                logger.e { "Refusing pro on a receipt we could not write to disk" }
                return StoreResult.WRITE_FAILED
            }
            WriteResult.WRITTEN -> Unit
        }
        lapsedReceipt = if (unlocks) null else jwt
        val wasPro = if (unlocks) _hasPro.getAndUpdate { true } else _hasPro.value
        _sku.value = sku
        _formattedPrice.value = formattedPrice
        _provider.value = provider
        _terms.value = terms
        if (unlocks && !wasPro) {
            syncAdapters().sync(SyncSource.PURCHASE_COMPLETED)
        }
        exp?.let {
            scheduleRefresh(
                entitlement = entitlement,
                exp = it,
                interval = if (unlocks) RETRY_INTERVAL_SECONDS else lapsedRetryIntervalSeconds,
            )
        }
        return StoreResult.STORED
    }

    private fun scheduleRefresh(
        entitlement: StoredEntitlement,
        exp: Long,
        interval: Long = RETRY_INTERVAL_SECONDS,
    ) {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            var wait = interval
            while (true) {
                val now = currentTimeMillis() / 1000
                val refreshAt = maxOf(exp - REFRESH_LEAD_SECONDS, lastRefreshAttempt + wait)
                if (refreshAt > now) {
                    delay((refreshAt - now) * 1000)
                }
                val outcome = checkLock.withLock {
                    attemptRefresh(entitlement).also {
                        if (it == RefreshOutcome.UNANSWERED &&
                            currentTimeMillis() / 1000 >= exp + GRACE_PERIOD_SECONDS
                        ) {
                            logger.i { "Grace period exceeded, dropping to free tier" }
                            _hasPro.value = false
                        }
                    }
                }
                when (outcome) {
                    RefreshOutcome.RENEWED -> break
                    RefreshOutcome.LAPSED -> wait = lapsedRetryIntervalSeconds
                    RefreshOutcome.UNANSWERED -> Unit
                }
            }
        }
    }

    private suspend fun attemptRefresh(entitlement: StoredEntitlement): RefreshOutcome {
        lastRefreshAttempt = currentTimeMillis() / 1000
        return when (val result = callRefresh(entitlement.refreshToken, entitlement.provider)) {
            is RefreshResult.Success -> {
                val granted = grantEntitlement(
                    jwt = result.jwt,
                    refreshToken = result.refreshToken,
                    sku = result.sku,
                    formattedPrice = result.formattedPrice,
                    provider = entitlement.provider,
                    terms = entitlement.terms,
                )
                if (granted != StoreResult.STORED) {
                    logger.e { "Refreshed entitlement was not stored, keeping the stored one" }
                    RefreshOutcome.UNANSWERED
                } else {
                    logger.i { "Purchase entitlement refreshed" }
                    RefreshOutcome.RENEWED
                }
            }
            RefreshResult.Revoked -> {
                logger.i { "Subscription is not covering now, locking but keeping the receipt" }
                lapsedReceipt = entitlement.jwt
                _hasPro.value = false
                RefreshOutcome.LAPSED
            }
            RefreshResult.Failed -> RefreshOutcome.UNANSWERED
        }
    }

    private suspend fun load(): LoadResult {
        val decrypted = try {
            storage.read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Cannot read entitlement, encryption key unavailable" }
            return LoadResult.KeyUnavailable
        }
        if (decrypted == null) {
            if (storage.exists()) {
                logger.e { "Entitlement is empty or could not be decrypted, ignoring it" }
            }
            return LoadResult.Missing
        }
        return try {
            LoadResult.Loaded(json.decodeFromString(StoredEntitlement.serializer(), decrypted))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Failed to parse entitlement, ignoring it" }
            LoadResult.Missing
        }
    }

    private fun verifySignature(jwt: String): Boolean {
        return try {
            val parts = jwt.split(".")
            if (parts.size != 3) return false
            val der = rawEcdsaToDer(base64Url.decode(parts[2])) ?: return false
            verifyEs256(
                publicKey = publicKey,
                signed = "${parts[0]}.${parts[1]}".encodeToByteArray(),
                derSignature = der,
            )
        } catch (e: Exception) {
            logger.e(e) { "JWT signature verification failed" }
            false
        }
    }

    private fun parsePayload(jwt: String): JwtPayload? {
        return try {
            val payloadJson = base64Url.decode(jwt.split(".")[1]).decodeToString()
            json.decodeFromString(JwtPayload.serializer(), payloadJson)
        } catch (e: Exception) {
            logger.e(e) { "Failed to parse JWT payload" }
            null
        }
    }

    private suspend fun callRefresh(
        refreshToken: String,
        provider: EntitlementProvider,
    ): RefreshResult {
        val url = when (provider) {
            EntitlementProvider.GITHUB_SPONSOR ->
                "${serverEnvironment.caldavUrl}/desktop/github/refresh"
            EntitlementProvider.PLAY, EntitlementProvider.STRIPE, EntitlementProvider.APP_STORE ->
                "${serverEnvironment.caldavUrl}/desktop/refresh"
        }
        return try {
            val (code, body) = httpClientFactory.withClient(refreshCallTimeoutMillis) { client ->
                val response = client.post(url) {
                    jsonBody(
                        json,
                        RefreshRequest.serializer(),
                        RefreshRequest(refresh_token = refreshToken),
                    )
                }
                response.status.value to response.bodyAsText()
            }
            if (code !in 200..299) {
                if (code == 402) {
                    RefreshResult.Revoked
                } else {
                    logger.w { "Entitlement refresh failed: HTTP $code" }
                    RefreshResult.Failed
                }
            } else {
                val result = json.decodeFromString(RefreshResponse.serializer(), body)
                if (result.jwt == null || result.refresh_token == null) {
                    logger.w { "Entitlement refresh response has no jwt or refresh token" }
                    RefreshResult.Failed
                } else {
                    RefreshResult.Success(
                        jwt = result.jwt,
                        refreshToken = result.refresh_token,
                        sku = result.sku,
                        formattedPrice = result.formatted_price,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logger.e(e) { "Failed to refresh purchase entitlement" }
            RefreshResult.Failed
        }
    }

    private suspend fun callCheck(entitlement: StoredEntitlement): CheckResponse? {
        val url = when (entitlement.provider) {
            EntitlementProvider.GITHUB_SPONSOR -> return null
            EntitlementProvider.PLAY, EntitlementProvider.STRIPE, EntitlementProvider.APP_STORE ->
                "${serverEnvironment.caldavUrl}/desktop/check"
        }
        return try {
            val (code, body) = httpClientFactory.withClient(refreshCallTimeoutMillis) { client ->
                val response = client.post(url) {
                    jsonBody(
                        json,
                        CheckRequest.serializer(),
                        CheckRequest(purchase_jwt = entitlement.jwt),
                    )
                }
                response.status.value to response.bodyAsText()
            }
            if (code !in 200..299) {
                logger.w { "Entitlement check failed: HTTP $code" }
                return null
            }
            json.decodeFromString(CheckResponse.serializer(), body).takeIf { it.sku != null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logger.e(e) { "Failed to check purchase entitlement" }
            null
        }
    }
}
