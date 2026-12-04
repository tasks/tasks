package org.tasks.billing

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.tasks.InMemoryDataStore
import org.tasks.analytics.AnalyticsEvents
import org.tasks.auth.HeldPurchaseClaim
import org.tasks.auth.TasksServerEnvironment
import org.tasks.caldav.AppleSubscriptionResult
import org.tasks.caldav.CaldavClientFactory
import org.tasks.caldav.StripeSubscriptionResult
import org.tasks.caldav.TasksAccountClient
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.http.OkHttpClientFactory
import org.tasks.http.OkHttpKtorClientFactory
import org.tasks.preferences.TasksPreferences
import org.tasks.security.KeyProvider
import org.tasks.security.KeyStoreEncryption
import org.tasks.sync.SyncAdapters
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class StripePurchasesTest {
    private lateinit var dir: File
    private lateinit var scope: CoroutineScope
    private lateinit var server: MockWebServer

    private var checkedSku: String? = null
    private var checkedCreditCents: Int? = null
    private var refreshed: StripePurchase? = null
    private val spentRefreshTokens = mutableListOf<String>()

    private val json = Json { ignoreUnknownKeys = true }
    private val keyProvider = object : KeyProvider {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

        @Volatile
        var locked = false

        override fun getKey(): SecretKey =
            if (locked) throw IllegalStateException("Encryption key unavailable") else key
    }
    private val encryption = KeyStoreEncryption(keyProvider)
    private val keyPair = KeyPairGenerator.getInstance("EC")
        .apply { initialize(ECGenParameterSpec("secp256r1")) }
        .generateKeyPair()
    private val imposterKey = KeyPairGenerator.getInstance("EC")
        .apply { initialize(ECGenParameterSpec("secp256r1")) }
        .generateKeyPair()
        .private

    private val tasksAccount = CaldavAccount(
        uuid = "tasks-1",
        username = "alice",
        password = "s3cret",
        url = "https://caldav.example.com/caldav/alice/",
        accountType = CaldavAccount.TYPE_TASKS,
    )

    private var accounts = listOf(tasksAccount)
    private var claimResult: StripeSubscriptionResult = StripeSubscriptionResult.Claimed
    private var claims = 0
    private var accountJson: String? = null
    private val credentialClaims = mutableListOf<Pair<String, String>>()
    private var failCredentialClaims = false
    private val changeReceipts = mutableListOf<String?>()
    private val portalReceipts = mutableListOf<String?>()
    private val cloudAnnual = BillingOption(
        priceId = "pri_30",
        sku = "annual_30",
        amountCents = 2999,
        entitles = true,
    )
    private var restore: StripeRestore = StripeRestore.Failed
    private var checkoutStatus: StripeCheckoutStatus = StripeCheckoutStatus.Pending
    private var change: StripeChange = StripeChange.Failed
    private val onboardingSteps = mutableListOf<String>()

    private val accountFlow = MutableSharedFlow<List<CaldavAccount>>(replay = 1)
    private var watchThrows = false
    private var signInAttempts = 0
    private var failAccountLookup = false
    private val errors = mutableListOf<Pair<Long, String?>>()

    private val caldavDao = mock<CaldavDao> {
        on { watchAccounts() } doAnswer {
            if (watchThrows) throw IllegalStateException("database closed") else accountFlow
        }
        onBlocking { getAccounts() } doAnswer {
            signInAttempts++
            if (failAccountLookup) throw IllegalStateException("database busy") else accounts
        }
        onBlocking { getAccounts(any<List<Int>>()) } doAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            val types = invocation.getArgument<List<Int>>(0)
            accounts.filter { it.accountType in types }
        }
        onBlocking { setError(any(), anyOrNull()) } doAnswer {
            errors.add(it.getArgument<Long>(0) to it.getArgument<String?>(1))
            Unit
        }
    }

    private val accountClient = object : TasksAccountClient {
        override suspend fun generateNewPassword(description: String?) = null
        override suspend fun deletePassword(id: Int) = Unit
        override suspend fun registerPushToken(token: String, provider: String?) = Unit
        override suspend fun unregisterPushToken(token: String) = Unit
        override suspend fun getAccount(): String? = accountJson
        override suspend fun regenerateInboundEmail() = null
        override suspend fun setInboundCalendar(calendar: String?) = null
        override suspend fun claimStripeSubscription(purchaseJwt: String): StripeSubscriptionResult {
            claims++
            return claimResult
        }
        override suspend fun deleteAccount(confirm: String) = false
        override suspend fun claimAppleSubscription(signedTransaction: String) =
            AppleSubscriptionResult.Failed
        override fun close() = Unit
    }

    private val clientFactory = object : CaldavClientFactory {
        override suspend fun forUrl(url: String?, username: String?, password: String?) =
            throw UnsupportedOperationException()
        override suspend fun forAccount(account: CaldavAccount, url: String?) =
            throw UnsupportedOperationException()
        override suspend fun forTasksAccount(account: CaldavAccount) = accountClient
        override suspend fun forTasksCredentials(username: String, token: String): TasksAccountClient {
            if (failCredentialClaims) {
                throw IOException("no route to host")
            }
            credentialClaims.add(username to token)
            return accountClient
        }
    }

    private val checkoutReceipts = mutableListOf<String?>()

    private var checkout: StripeCheckout = StripeCheckout.Failed

    private val stripeClient = object : StripeClient {
        override suspend fun prices(): List<BillingOption>? = null
        override suspend fun createCheckout(priceId: String?, purchaseJwt: String?): StripeCheckout {
            checkoutReceipts.add(purchaseJwt)
            return checkout
        }
        override suspend fun changePlan(priceId: String, purchaseJwt: String?): StripeChange {
            changeReceipts.add(purchaseJwt)
            return change
        }
        override suspend fun pollCheckout(code: String) = checkoutStatus
        override suspend fun requestRestoreCode(email: String) = StripeRestoreRequest.Sent
        override suspend fun verifyRestoreCode(email: String, code: String) = restore
        override suspend fun portalUrl(purchaseJwt: String?): String? {
            portalReceipts.add(purchaseJwt)
            return null
        }
    }

    private val tasksPreferences = TasksPreferences(InMemoryDataStore())

    private val httpClient = OkHttpClient()

    private val ktorClientFactory = OkHttpKtorClientFactory(object : OkHttpClientFactory {
        override suspend fun newClient(
            foreground: Boolean,
            cookieKey: String?,
            block: (OkHttpClient.Builder) -> Unit,
        ) = httpClient.newBuilder().apply(block).build()
    })

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("stripe-purchases-test").toFile()
        scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    if (request.path?.endsWith("/desktop/refresh") == true) {
                        spentRefreshTokens.add(
                            request.body.readUtf8()
                                .substringAfter(""""refresh_token":"""")
                                .substringBefore('"'),
                        )
                        refresh()
                    } else {
                        check()
                    }

                private fun refresh(): MockResponse = refreshed
                    ?.let {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """{"jwt":"${it.purchaseJwt}",""" +
                                    """"refresh_token":"${it.refreshToken}",""" +
                                    """"sku":"${it.sku}"}"""
                            )
                    }
                    ?: MockResponse().setResponseCode(402)

                private fun check(): MockResponse = checkedSku
                    ?.let {
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "application/json")
                            .setBody(
                                """{"sku":"$it","formatted_price":"USD 29.99"""" +
                                    (checkedCreditCents?.let { cents ->
                                        ""","credit_cents":$cents,"credit_currency":"EUR""""
                                    } ?: "") + "}"
                            )
                    }
                    ?: MockResponse().setResponseCode(404)
            }
            start()
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
        httpClient.dispatcher.cancelAll()
        server.shutdown()
        httpClient.connectionPool.evictAll()
        httpClient.dispatcher.executorService.shutdown()
        dir.deleteRecursively()
    }

    private fun entitlement() = PurchaseEntitlement(
        dataDir = dir.path,
        encryption = encryption,
        httpClientFactory = ktorClientFactory,
        serverEnvironment = mock<TasksServerEnvironment> {
            on { caldavUrl } doReturn server.url("/").toString().trimEnd('/')
        },
        scope = scope,
        json = json,
        syncAdapters = { mock<SyncAdapters>() },
        publicKeyBase64 = Base64.getEncoder().encodeToString(keyPair.public.encoded),
    )

    private fun purchases(entitlement: PurchaseEntitlement = entitlement()) = StripePurchases(
        client = stripeClient,
        entitlement = entitlement,
        caldavDao = caldavDao,
        clientFactory = clientFactory,
        accountData = TasksAccountDataRepository(clientFactory, caldavDao, tasksPreferences),
        tasksPreferences = tasksPreferences,
        logOnboarding = { onboardingSteps.add(it) },
    )

    private fun purchase(
        key: PrivateKey = keyPair.private,
        sku: String = "monthly_03",
    ) = StripePurchase(
        purchaseJwt = jwt(key),
        refreshToken = "refresh-1",
        sku = sku,
        formattedPrice = "USD 3.00",
    )

    @Test
    fun aCheckoutNamesTheCustomerThisDeviceAlreadyBoughtOn() = runBlocking {
        val entitlement = entitlement()
        val held = purchase()
        purchases(entitlement).keep(held)

        purchases(entitlement).createCheckout(null)

        assertEquals(listOf(held.purchaseJwt), checkoutReceipts)
    }

    @Test
    fun aDeviceThatHasBoughtNothingOpensAPlainCheckout() = runBlocking {
        purchases().createCheckout(null)

        assertEquals(listOf<String?>(null), checkoutReceipts)
    }

    @Test
    fun aSubscriptionRenewedElsewhereIsCollectedRatherThanRepriced() = runBlocking {
        val entitlement = entitlement()
        purchases(entitlement).keep(purchase(), covered = false)
        checkout = StripeCheckout.SubscriptionExists(
            product = "annual_30",
            receipt = StripeReceipt(jwt(), "annual_30", "USD 30.00"),
        )

        val result = purchases(entitlement).createCheckout(null)

        assertEquals(StripeCheckout.Collected(StripeRestoreOutcome.Restored), result)
        assertTrue(entitlement.hasPro.first())
        assertEquals("annual_30", entitlement.sku.first())
    }

    @Test
    fun aSubscriptionBoughtOnAnotherDeviceIsCollectedWithoutACelebration() = runBlocking {
        accounts = emptyList()
        val entitlement = entitlement()
        purchases(entitlement).keep(purchase(sku = "annual_01"), covered = false)
        checkout = StripeCheckout.SubscriptionExists(
            product = "monthly_03",
            receipt = StripeReceipt(jwt(), "monthly_03", "USD 3.00"),
        )

        purchases(entitlement).createCheckout(null)

        assertTrue(entitlement.hasPro.first())
        assertFalse(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
        assertTrue(onboardingSteps.isEmpty())
    }

    @Test
    fun aReceiptMintedOnThisDevicesRowKeepsTheRefreshTokenItAlreadyHolds() = runBlocking {
        val entitlement = entitlement()
        purchases(entitlement).keep(purchase().copy(refreshToken = "refresh-9"), covered = false)
        checkout = StripeCheckout.SubscriptionExists(
            product = "annual_30",
            receipt = StripeReceipt(jwt(), "annual_30"),
        )

        purchases(entitlement).createCheckout(null)
        entitlement.retryRefresh()

        assertEquals(listOf("refresh-9"), spentRefreshTokens)
    }

    @Test
    fun aRefusalWithNoReceiptIsHandedBackAsItCame() = runBlocking {
        checkout = StripeCheckout.SubscriptionExists(product = "annual_30")

        val result = purchases().createCheckout(null)

        assertEquals(StripeCheckout.SubscriptionExists(product = "annual_30"), result)
    }

    @Test
    fun aLockedDeviceRefusedAReceiptSpendsItsRefreshToken() = runBlocking {
        val entitlement = entitlement()
        purchases(entitlement).keep(purchase(), covered = false)
        checkout = StripeCheckout.SubscriptionExists(product = "annual_30")
        refreshed = purchase(sku = "annual_30").copy(refreshToken = "refresh-2")

        val result = purchases(entitlement).createCheckout(null)

        assertEquals(StripeCheckout.Collected(StripeRestoreOutcome.Restored), result)
        assertTrue(entitlement.hasPro.first())
        assertEquals("annual_30", entitlement.sku.first())
    }

    @Test
    fun aRefreshThatIsStillRefusedSendsThemToRestore() = runBlocking {
        val entitlement = entitlement()
        purchases(entitlement).keep(purchase(), covered = false)
        checkout = StripeCheckout.SubscriptionExists(product = "annual_30")

        val result = purchases(entitlement).createCheckout(null)

        assertEquals(StripeCheckout.RestoreRequired, result)
        assertFalse(entitlement.hasPro.first())
    }

    @Test
    fun anUnlockedDeviceHasNoRowToRecover() = runBlocking {
        val entitlement = entitlement()
        purchases(entitlement).keep(purchase())
        checkout = StripeCheckout.SubscriptionExists(product = "annual_30")
        refreshed = purchase(sku = "annual_30")

        val result = purchases(entitlement).createCheckout(null)

        assertEquals(StripeCheckout.SubscriptionExists(product = "annual_30"), result)
        assertEquals("monthly_03", entitlement.sku.first())
    }

    @Test
    fun aRowRecoveredAtTheTillStartsNoCelebrationEither() = runBlocking {
        accounts = emptyList()
        val entitlement = entitlement()
        purchases(entitlement).keep(purchase(sku = "annual_01"), covered = false)
        checkout = StripeCheckout.SubscriptionExists(product = "monthly_03")
        refreshed = purchase(sku = "monthly_03").copy(refreshToken = "refresh-2")

        val result = purchases(entitlement).createCheckout(null)

        assertEquals(StripeCheckout.Collected(StripeRestoreOutcome.Restored), result)
        assertFalse(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
        assertTrue(onboardingSteps.isEmpty())
    }

    @Test
    fun aReceiptTheSubscriptionHasOutlivedIsNotAPlanToChange() = runBlocking {
        val lapsed = System.currentTimeMillis() / 1000 - 30 * 24 * 60 * 60
        entitlement().storeEntitlement(
            jwt = jwt(exp = lapsed),
            refreshToken = "refresh-1",
            sku = "annual_30",
            provider = EntitlementProvider.STRIPE,
        )
        val reloaded = entitlement()
        reloaded.initialize()
        reloaded.awaitReady()

        assertFalse(reloaded.hasPro.first())
        assertNull(purchases(reloaded).currentPlan())
    }

    @Test
    fun aReceiptForAnEndedSubscriptionIsKeptWithoutUnlocking() = runBlocking {
        val entitlement = entitlement()
        val held = purchase()

        val outcome = purchases(entitlement).keep(held, covered = false)

        assertEquals(StripeRestoreOutcome.Ended, outcome)
        assertFalse(entitlement.hasPro.first())
        assertEquals(held.purchaseJwt, entitlement.getJwt())
        assertEquals("monthly_03", entitlement.sku.first())
    }

    @Test
    fun anEndedSubscriptionOnAnotherAccountStillNamesThatAccount() = runBlocking {
        claimResult = StripeSubscriptionResult.TokenInUse("a***@example.com")

        val outcome = purchases().keep(purchase(), covered = false)

        assertEquals(StripeRestoreOutcome.AccountInUse("a***@example.com"), outcome)
    }

    @Test
    fun aLapsedCardReceiptStillNamesTheCustomerToBuyOn() = runBlocking {
        val entitlement = entitlement()
        val purchases = purchases(entitlement)
        assertFalse(purchases.hasStripeCustomer())

        purchases.keep(purchase(), covered = false)

        assertTrue(purchases.hasStripeCustomer())
    }

    @Test
    fun aKeptPurchaseUnlocksThisDevice() = runBlocking {
        val entitlement = entitlement()

        val outcome = purchases(entitlement).keep(purchase())

        assertEquals(StripeRestoreOutcome.Restored, outcome)
        assertTrue(entitlement.hasPro.first())
        assertEquals("monthly_03", entitlement.sku.first())
        assertEquals(EntitlementProvider.STRIPE, entitlement.provider.first())
    }

    @Test
    fun aGitHubSponsorshipOnThisDeviceIsCoverageElsewhere() = runBlocking {
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(keyPair.private),
            refreshToken = "refresh-1",
            sku = "annual_01",
            provider = EntitlementProvider.GITHUB_SPONSOR,
        )

        assertEquals(
            ForeignCoverage(covered = true, source = UnlockSource.GITHUB),
            purchases(entitlement).coveredElsewhere(),
        )
    }

    @Test
    fun aCardSubscriptionOnThisDeviceIsNotCoverageElsewhere() = runBlocking {
        val entitlement = entitlement()
        purchases(entitlement).keep(purchase())

        assertEquals(ForeignCoverage(), purchases(entitlement).coveredElsewhere())
    }

    @Test
    fun aKeptPurchaseFundsTheSignedInAccount() = runBlocking {
        purchases().keep(purchase())

        assertEquals(1, claims)
    }

    @Test
    fun aPurchaseThatCannotBeStoredIsNeverClaimed() = runBlocking {
        val entitlement = entitlement()

        val outcome = purchases(entitlement).keep(purchase(key = imposterKey))

        assertEquals(StripeRestoreOutcome.StorageFailed(encryptionFailed = false), outcome)
        assertEquals(0, claims)
        assertFalse(entitlement.hasPro.first())
    }

    @Test
    fun aLockedKeychainNamesItselfInTheRestoreFailure() = runBlocking {
        keyProvider.locked = true

        val outcome = purchases().keep(purchase())

        assertEquals(StripeRestoreOutcome.StorageFailed(encryptionFailed = true), outcome)
        assertEquals(0, claims)
    }

    @Test
    fun aSubscriptionBelowTheCloudFloorAsksForAnUpgrade() = runBlocking {
        claimResult = StripeSubscriptionResult.InsufficientSubscription

        assertEquals(StripeRestoreOutcome.NeedsUpgrade, purchases().keep(purchase()))
    }

    @Test
    fun aRejectedPasswordAsksTheAccountToSignInAgain() = runBlocking {
        claimResult = StripeSubscriptionResult.Unauthorized

        purchases().keep(purchase())

        assertEquals(listOf(tasksAccount.id to CaldavAccount.ERROR_UNAUTHORIZED), errors)
    }

    @Test
    fun aSupporterSubscriptionRestoredWithNoAccountStillAsksForAnUpgrade() = runBlocking {
        accounts = emptyList()
        val entitlement = entitlement()

        val outcome = purchases(entitlement).restore(purchase(sku = "annual_01"))

        assertEquals(StripeRestoreOutcome.NeedsUpgrade, outcome)
        assertTrue(entitlement.hasPro.first())
    }

    @Test
    fun aSupporterSubscriptionIsEnoughForTheCaldavItWasRestoredFor() = runBlocking {
        accounts = emptyList()
        val entitlement = entitlement()

        val outcome = purchases(entitlement)
            .restore(purchase(sku = "annual_01"), requireCloud = false)

        assertEquals(StripeRestoreOutcome.Restored, outcome)
        assertTrue(entitlement.hasPro.first())
    }

    @Test
    fun aCloudSubscriptionRestoredWithNoAccountIsSimplyRestored() = runBlocking {
        accounts = emptyList()

        assertEquals(StripeRestoreOutcome.Restored, purchases().restore(purchase()))
    }

    @Test
    fun aSupporterSubscriptionThatEndedIsNotAnUpgradePitch() = runBlocking {
        accounts = emptyList()

        val outcome = purchases().restore(purchase(sku = "annual_01"), covered = false)

        assertEquals(StripeRestoreOutcome.Ended, outcome)
    }

    @Test
    fun aSupporterTierBoughtAtTheTillIsNotAskedToUpgrade() = runBlocking {
        accounts = emptyList()
        checkoutStatus = StripeCheckoutStatus.Complete(purchase(sku = "annual_01"))

        assertEquals(
            StripeCollection.Collected(StripeRestoreOutcome.Restored),
            purchases().collectCheckout("c0de"),
        )
    }

    @Test
    fun aSubscriptionFundingAnotherAccountNamesIt() = runBlocking {
        claimResult = StripeSubscriptionResult.TokenInUse("b**@e**.com")

        assertEquals(
            StripeRestoreOutcome.AccountInUse("b**@e**.com"),
            purchases().keep(purchase()),
        )
    }

    @Test
    fun aClaimThatFailsStillLeavesTheAppUnlocked() = runBlocking {
        claimResult = StripeSubscriptionResult.Unavailable
        val entitlement = entitlement()

        assertEquals(StripeRestoreOutcome.Restored, purchases(entitlement).keep(purchase()))
        assertTrue(entitlement.hasPro.first())
    }

    @Test
    fun withNoAccountThereIsNothingToClaimOnto() = runBlocking {
        accounts = emptyList()
        val entitlement = entitlement()

        assertEquals(StripeRestoreOutcome.Restored, purchases(entitlement).keep(purchase()))
        assertEquals(0, claims)
        assertTrue(entitlement.hasPro.first())
    }

    @Test
    fun aPlanChangeClaimsTheUpgradedPurchase() = runBlocking {
        val purchases = purchases()
        purchases.keep(purchase(sku = "annual_04"))
        change = StripeChange.Changed(entitles = true)
        checkedSku = "annual_30"

        purchases.changePlan(cloudAnnual)

        assertEquals(1, claims)
    }

    @Test
    fun aPlanChangeToCloudClaimsEvenWhenTheTierCheckFails() = runBlocking {
        val purchases = purchases()
        purchases.keep(purchase(sku = "annual_04"))
        change = StripeChange.Changed(entitles = true)

        purchases.changePlan(cloudAnnual)

        assertEquals(1, claims)
    }

    @Test
    fun aPlanChangeWithoutCloudClaimsNothing() = runBlocking {
        val purchases = purchases()
        purchases.keep(purchase(sku = "annual_04"))
        change = StripeChange.Changed(entitles = false)
        checkedSku = "annual_06"

        purchases.changePlan(cloudAnnual)

        assertEquals(0, claims)
    }

    @Test
    fun aPlanChangeSendsTheReceiptItHolds() = runBlocking {
        val entitlement = entitlement()
        val purchases = purchases(entitlement)
        purchases.keep(purchase(sku = "annual_04"))
        changeReceipts.clear()
        change = StripeChange.Changed(entitles = true)

        purchases.changePlan(cloudAnnual)

        assertEquals(listOf(entitlement.getJwt()), changeReceipts)
    }

    @Test
    fun aPlanChangeWithNothingHeldSendsNoReceipt() = runBlocking {
        changeReceipts.clear()
        change = StripeChange.Changed(entitles = true)

        purchases().changePlan(cloudAnnual)

        assertEquals(listOf<String?>(null), changeReceipts)
    }

    @Test
    fun aVerifiedCodeIsNotKeptUntilItIsRestored() = runBlocking {
        restore = StripeRestore.Restored(purchase())
        val entitlement = entitlement()

        val result = purchases(entitlement).verifyRestoreCode("alice@example.com", "123456")

        assertTrue(result is StripeRestore.Restored)
        assertFalse(entitlement.hasPro.first())
    }

    @Test
    fun aRejectedCodeKeepsNothing() = runBlocking {
        restore = StripeRestore.InvalidCode
        val entitlement = entitlement()

        val result = purchases(entitlement).verifyRestoreCode("alice@example.com", "000000")

        assertEquals(StripeRestore.InvalidCode, result)
        assertFalse(entitlement.hasPro.first())
    }

    @Test
    fun aCollectedCheckoutIsKept() = runBlocking {
        checkoutStatus = StripeCheckoutStatus.Complete(purchase())
        val entitlement = entitlement()

        val result = purchases(entitlement).collectCheckout("c0de")

        assertEquals(StripeCollection.Collected(StripeRestoreOutcome.Restored), result)
        assertTrue(entitlement.hasPro.first())
    }

    @Test
    fun aServerThatCannotAnswerIsNotACheckoutStillWaitingToBePaid() = runBlocking {
        val purchases = purchases()

        checkoutStatus = StripeCheckoutStatus.Unavailable
        assertEquals(StripeCollection.Unreachable, purchases.collectCheckout("c0de"))

        checkoutStatus = StripeCheckoutStatus.Failed
        assertEquals(StripeCollection.Unreachable, purchases.collectCheckout("c0de"))
    }

    @Test
    fun aRestoredSubscriptionKeepsWhatTheServerSaidAboutIt() = runBlocking {
        val entitlement = entitlement()
        val terms = PurchaseTerms(status = "canceled", expires = 1793481600000L)

        purchases(entitlement).restore(purchase(), terms = terms)

        assertEquals(terms, entitlement.terms.first())
        assertEquals(terms, purchases(entitlement).currentPlan(refresh = false)?.terms)
    }

    @Test
    fun aRateLimitedPollCarriesTheWaitBack() = runBlocking {
        checkoutStatus = StripeCheckoutStatus.RateLimited(retryAfterMillis = 20_000L)

        assertEquals(
            StripeCollection.RateLimited(retryAfterMillis = 20_000L),
            purchases().collectCheckout("c0de"),
        )
    }

    @Test
    fun aCloudPurchaseWithNoAccountHandsOverToTheCelebration() = runBlocking {
        accounts = emptyList()
        checkoutStatus = StripeCheckoutStatus.Complete(purchase(sku = "monthly_03"))

        purchases().collectCheckout("c0de")

        assertTrue(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
        assertEquals(listOf(AnalyticsEvents.CloudOnboarding.TRIGGERED), onboardingSteps)
    }

    @Test
    fun anUpgradeToCloudWithNoAccountHandsOverToTheCelebration() = runBlocking {
        accounts = emptyList()
        change = StripeChange.Changed(entitles = true)

        purchases().changePlan(cloudAnnual)

        assertTrue(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
    }

    @Test
    fun aTierThatMovedWhileWeWereAwayStartsNoCelebration() = runBlocking {
        accounts = emptyList()
        val entitlement = entitlement()
        val purchases = purchases(entitlement)
        purchases.keep(purchase(sku = "annual_04"))
        checkedSku = "annual_30"

        assertEquals(StripePlan("annual_30"), purchases.currentPlan())

        assertFalse(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
        assertTrue(onboardingSteps.isEmpty())
    }

    @Test
    fun theCurrentPlanCarriesWhatTheCheckSaidAboutIt() = runBlocking {
        accounts = emptyList()
        val entitlement = entitlement()
        val purchases = purchases(entitlement)
        purchases.keep(purchase(sku = "annual_04"))
        checkedSku = "annual_30"
        checkedCreditCents = 900

        val plan = purchases.currentPlan()

        assertEquals("annual_30", plan?.sku)
        assertEquals(900, plan?.terms?.creditCents)
        assertEquals("EUR", plan?.terms?.creditCurrency)
    }

    @Test
    fun coverageNamesTheProviderThatBillsForIt() = runBlocking {
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"play","isActive":true,"product":"annual_30"}]}""",
        )

        val coverage = purchases().coveredElsewhere()

        assertTrue(coverage.covered)
        assertEquals(UnlockSource.GOOGLE_PLAY, coverage.source)
    }

    @Test
    fun coverageNamesTheAppStore() = runBlocking {
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"apple","isActive":true,"product":"annual_30"}]}""",
        )

        val coverage = purchases().coveredElsewhere()

        assertTrue(coverage.covered)
        assertEquals(UnlockSource.APP_STORE, coverage.source)
    }

    @Test
    fun coverageLeavesAProviderItCannotNameUnnamed() = runBlocking {
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"paddle","isActive":true,"product":"annual_30"}]}""",
        )

        val coverage = purchases().coveredElsewhere()

        assertTrue(coverage.covered)
        assertNull(coverage.source)
    }

    @Test
    fun aCardSubscriptionOfTheirOwnIsNotForeignCoverage() = runBlocking {
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"stripe","isActive":true,"product":"annual_30"}]}""",
        )

        val coverage = purchases().coveredElsewhere()

        assertFalse(coverage.covered)
        assertNull(coverage.source)
    }

    @Test
    fun asignedInPlanCarriesWhatTheAccountSaidAboutIt() = runBlocking {
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"stripe","isActive":true,"product":"annual_30",""" +
                """"trial_end":1760000000000}],"credit_cents":900,"credit_currency":"USD"}""",
        )

        val plan = purchases().currentPlan()

        assertEquals("annual_30", plan?.sku)
        assertEquals(1760000000000L, plan?.terms?.trialEnd)
        assertEquals(900, plan?.terms?.creditCents)
        assertEquals("USD", plan?.terms?.creditCurrency)
    }

    @Test
    fun aCloudTrialIsNotHiddenByASupporterRowsStatus() = runBlocking {
        val trialEnd = System.currentTimeMillis() + 7 * 24 * 60 * 60 * 1000L
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"stripe","isActive":true,"product":"annual_30",""" +
                """"trial_end":$trialEnd}],"supporter":[{"provider":"stripe",""" +
                """"product":"annual_01","status":"active"}]}""",
        )

        val plan = purchases().currentPlan()

        assertEquals(trialEnd, plan?.trialEnd)
    }

    @Test
    fun aChangeReadsTheNewTierBackWithoutSpendingTheToken() = runBlocking {
        val entitlement = entitlement()
        val purchases = purchases(entitlement)
        purchases.keep(purchase(sku = "annual_04"))
        checkedSku = "annual_30"
        change = StripeChange.Changed(entitles = true)

        purchases.changePlan(cloudAnnual)

        assertEquals("annual_30", entitlement.sku.first())
        assertEquals("/desktop/check", server.takeRequest(5, TimeUnit.SECONDS)?.path)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun theCustomerPortalIsOpenedOnTheReceiptWeHold() = runBlocking {
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.STRIPE,
        )

        purchases(entitlement).portalUrl()

        assertEquals(listOf(entitlement.getJwt()), portalReceipts)
    }

    @Test
    fun aPortalForSomeoneHoldingNothingFallsBackToTheSession() = runBlocking {
        purchases().portalUrl()

        assertEquals(listOf(null), portalReceipts)
    }

    @Test
    fun aDowngradeBelowTheCloudFloorCelebratesNothing() = runBlocking {
        accounts = emptyList()
        change = StripeChange.Changed(entitles = false)

        purchases().changePlan(cloudAnnual)

        assertFalse(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
    }

    @Test
    fun someoneAlreadySignedInNeedsNoCelebration() = runBlocking {
        checkoutStatus = StripeCheckoutStatus.Complete(purchase(sku = "monthly_03"))

        purchases().collectCheckout("c0de")

        assertFalse(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
        assertTrue(onboardingSteps.isEmpty())
    }

    @Test
    fun aSupporterTierBuysNoCloudSoThereIsNothingToSignInFor() = runBlocking {
        accounts = emptyList()
        checkoutStatus = StripeCheckoutStatus.Complete(purchase(sku = "annual_01"))

        purchases().collectCheckout("c0de")

        assertFalse(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
    }

    @Test
    fun aRestoreIsNotAPurchaseAndStartsNoCelebration() = runBlocking {
        accounts = emptyList()

        purchases().restore(purchase(sku = "monthly_03"))

        assertFalse(tasksPreferences.get(TasksPreferences.needsCloudOnboarding, false))
    }

    @Test
    fun anExpiredCodeIsNotWorthPollingAgain() = runBlocking {
        checkoutStatus = StripeCheckoutStatus.Gone

        assertEquals(StripeCollection.Gone, purchases().collectCheckout("c0de"))
    }

    @Test
    fun withNothingStoredThereIsNothingToClaimAtSignIn() = runBlocking {
        assertNull(purchases().claimStoredPurchase())
        assertEquals(0, claims)
    }

    @Test
    fun aHeldPurchaseIsClaimedAtSignIn() = runBlocking {
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.STRIPE,
        )
        claims = 0

        assertEquals(StripeSubscriptionResult.Claimed, purchases(entitlement).claimStoredPurchase())
    }

    @Test
    fun aSignInWhoseEmailDidNotMatchStillGetsTheJwt() = runBlocking {
        tasksPreferences.set(TasksPreferences.cachedAccountData, """{"subscriptions":[]}""")
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.STRIPE,
        )
        claims = 0

        assertEquals(StripeSubscriptionResult.Claimed, purchases(entitlement).claimStoredPurchase())
        assertEquals(1, claims)
    }

    @Test
    fun anAccountThatAlreadyHasOneIsLeftAlone() = runBlocking {
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"stripe","isActive":true}]}""",
        )
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.STRIPE,
        )
        claims = 0

        assertNull(purchases(entitlement).claimStoredPurchase())
        assertEquals(0, claims)
    }

    @Test
    fun aHeldPurchaseIsClaimedBeforeTheSignInAsksForAHomeSet() = runBlocking {
        accounts = emptyList()
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.STRIPE,
        )
        claims = 0

        purchases(entitlement).claimHeldPurchase("google_1234", "access-token")

        assertEquals(1, claims)
        assertEquals(listOf("google_1234" to "access-token"), credentialClaims)
    }

    @Test
    fun aSignInWithNothingHeldClaimsNothing() = runBlocking {
        assertEquals(
            HeldPurchaseClaim.NotClaimed,
            purchases().claimHeldPurchase("google_1234", "access-token"),
        )

        assertEquals(0, claims)
        assertTrue(credentialClaims.isEmpty())
    }

    @Test
    fun aSignInHoldingAPlayReceiptHasNothingToClaimAtStripe() = runBlocking {
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.PLAY,
        )

        assertEquals(
            HeldPurchaseClaim.NotClaimed,
            purchases(entitlement).claimHeldPurchase("google_1234", "access-token"),
        )

        assertEquals(0, claims)
        assertTrue(credentialClaims.isEmpty())
    }

    @Test
    fun aCoveringSubscriptionSpokenForNamesTheAccountHoldingIt() = runBlocking {
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.STRIPE,
        )
        claimResult = StripeSubscriptionResult.TokenInUse("b**@e**.com")

        assertEquals(
            HeldPurchaseClaim.CoveringAnotherAccount("b**@e**.com"),
            purchases(entitlement).claimHeldPurchase("google_1", "access-token"),
        )
    }

    @Test
    fun aReceiptThatCoversNothingDoesNotBlockSigningIn() = runBlocking {
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(exp = System.currentTimeMillis() / 1000 - 30 * 24 * 60 * 60),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.STRIPE,
        )
        claimResult = StripeSubscriptionResult.TokenInUse("b**@e**.com")

        assertEquals(
            HeldPurchaseClaim.NotClaimed,
            purchases(entitlement).claimHeldPurchase("google_1", "access-token"),
        )
    }

    @Test
    fun aFailedSignInClaimIsNotFatal() = runBlocking {
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.STRIPE,
        )
        failCredentialClaims = true

        assertEquals(
            HeldPurchaseClaim.NotClaimed,
            purchases(entitlement).claimHeldPurchase("google_1234", "access-token"),
        )
    }

    @Test
    fun aSignedInAccountIsClaimedOntoAsSoonAsItAppears() = runBlocking {
        purchases(storedPurchase()).claimOnSignIn(scope)

        accountFlow.emit(listOf(tasksAccount))

        assertEquals(1, await { claims >= 1 }.let { claims })
    }

    @Test
    fun aFailedClaimDoesNotStopUsWatchingForTheNextSignIn() = runBlocking {
        failAccountLookup = true
        purchases(storedPurchase()).claimOnSignIn(scope)

        accountFlow.emit(listOf(tasksAccount))
        await { signInAttempts >= 1 }
        failAccountLookup = false
        accountFlow.emit(listOf(tasksAccount.copy(uuid = "tasks-2")))

        await { claims >= 1 }
        assertEquals(1, claims)
    }

    @Test
    fun aDatabaseThatIsGoneTakesTheWatcherDownQuietly() = runBlocking {
        watchThrows = true
        val uncaught = mutableListOf<Throwable>()
        val handler = CoroutineExceptionHandler { _, e -> uncaught.add(e) }
        val watched = CoroutineScope(Dispatchers.Default + SupervisorJob() + handler)

        purchases().claimOnSignIn(watched)
        withTimeout(5_000) { watched.coroutineContext.job.children.toList().joinAll() }

        assertTrue(uncaught.isEmpty())
        watched.cancel()
    }

    @Test
    fun aReceiptFundingAnotherAccountMarksThisOne() = runBlocking {
        claimResult = StripeSubscriptionResult.TokenInUse("b**@e**.com")

        purchases().keep(purchase())

        assertEquals(
            listOf(tasksAccount.id to "${CaldavAccount.ERROR_PURCHASE_TOKEN_IN_USE}b**@e**.com"),
            errors,
        )
    }

    @Test
    fun aReceiptFromAnotherStoreIsNotClaimedAsACardSubscription() = runBlocking {
        tasksPreferences.set(TasksPreferences.cachedAccountData, """{"subscriptions":[]}""")
        val entitlement = entitlement()
        entitlement.storeEntitlement(
            jwt = jwt(),
            refreshToken = "refresh-1",
            provider = EntitlementProvider.GITHUB_SPONSOR,
        )

        assertNull(purchases(entitlement).claimStoredPurchase())
        assertEquals(0, claims)
    }

    @Test
    fun aPurchaseKeptOnAnAccountCoveredElsewhereIsNotClaimed() = runBlocking {
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"play","isActive":true}]}""",
        )
        claimResult = StripeSubscriptionResult.TokenInUse("b**@e**.com")

        assertEquals(StripeRestoreOutcome.Restored, purchases().keep(purchase(sku = "annual_30")))
        assertEquals(0, claims)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun aHeldPurchaseWithoutASkuIsStillClaimed() = runBlocking {
        assertEquals(StripeSubscriptionResult.Claimed, purchases(storedPurchase()).claimStoredPurchase())
    }

    @Test
    fun aSupporterPurchaseIsNeverClaimed() = runBlocking {
        val purchases = purchases(storedPurchase(sku = "annual_04"))

        assertEquals(StripeRestoreOutcome.Restored, purchases.keep(purchase(sku = "annual_04")))
        assertNull(purchases.claimStoredPurchase())
        assertEquals(HeldPurchaseClaim.NotClaimed, purchases.claimHeldPurchase("user", "token"))
        assertEquals(0, claims)
    }

    @Test
    fun aSignInClaimOnAReceiptFundingAnotherAccountLeavesTheErrorToSync() = runBlocking {
        val entitlement = storedPurchase(sku = "annual_30")
        claimResult = StripeSubscriptionResult.TokenInUse("b**@e**.com")

        purchases(entitlement).claimStoredPurchase()

        assertEquals(1, claims)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun aSignInClaimSkipsAnAccountCoveredElsewhere() = runBlocking {
        val entitlement = storedPurchase(sku = "annual_30")
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"play","isActive":true}]}""",
        )

        assertNull(purchases(entitlement).claimStoredPurchase())
        assertEquals(0, claims)
    }

    @Test
    fun paymentRequiredClaimsAHeldCloudReceipt() = runBlocking {
        assertEquals(
            PaymentRequiredOutcome.Claimed,
            purchases(storedPurchase(sku = "annual_30")).claimForPaymentRequired(),
        )
        assertEquals(1, claims)
    }

    @Test
    fun paymentRequiredClaimsEvenWhenTheCachedAccountLooksCoveredElsewhere() = runBlocking {
        val entitlement = storedPurchase(sku = "annual_30")
        tasksPreferences.set(
            TasksPreferences.cachedAccountData,
            """{"subscriptions":[{"provider":"play","isActive":true}]}""",
        )

        assertEquals(PaymentRequiredOutcome.Claimed, purchases(entitlement).claimForPaymentRequired())
        assertEquals(1, claims)
    }

    @Test
    fun paymentRequiredDoesNotClaimASupporterReceipt() = runBlocking {
        assertEquals(
            PaymentRequiredOutcome.NotClaimed,
            purchases(storedPurchase(sku = "annual_04")).claimForPaymentRequired(),
        )
        assertEquals(0, claims)
    }

    @Test
    fun paymentRequiredWithNothingHeldClaimsNothing() = runBlocking {
        assertEquals(PaymentRequiredOutcome.NotClaimed, purchases().claimForPaymentRequired())
        assertEquals(0, claims)
    }

    @Test
    fun paymentRequiredOnAReceiptFundingAnotherAccountNamesIt() = runBlocking {
        val entitlement = storedPurchase(sku = "annual_30")
        claimResult = StripeSubscriptionResult.TokenInUse("b**@e**.com")

        assertEquals(
            PaymentRequiredOutcome.InUse("b**@e**.com"),
            purchases(entitlement).claimForPaymentRequired(),
        )
    }

    @Test
    fun aClaimRefusedAsUnauthorizedAfterA402IsNotClaimed() = runBlocking {
        val entitlement = storedPurchase(sku = "annual_30")
        claimResult = StripeSubscriptionResult.Unauthorized

        assertEquals(PaymentRequiredOutcome.NotClaimed, purchases(entitlement).claimForPaymentRequired())
    }

    @Test
    fun aFailedClaimAfterA402IsNotClaimed() = runBlocking {
        val entitlement = storedPurchase(sku = "annual_30")
        claimResult = StripeSubscriptionResult.Unavailable

        assertEquals(PaymentRequiredOutcome.NotClaimed, purchases(entitlement).claimForPaymentRequired())
    }

    private suspend fun storedPurchase(sku: String? = null): PurchaseEntitlement {
        tasksPreferences.set(TasksPreferences.cachedAccountData, """{"subscriptions":[]}""")
        claims = 0
        return entitlement().also {
            it.storeEntitlement(
                jwt = jwt(),
                refreshToken = "refresh-1",
                sku = sku,
                provider = EntitlementProvider.STRIPE,
            )
        }
    }

    private suspend fun await(done: () -> Boolean) {
        withTimeout(5_000) {
            while (!done()) {
                delay(10)
            }
        }
    }

    private fun jwt(
        key: PrivateKey = keyPair.private,
        exp: Long = System.currentTimeMillis() / 1000 + 7 * 24 * 60 * 60,
    ): String {
        val header = encode("""{"alg":"ES256","typ":"JWT"}""".toByteArray())
        val payload = encode("""{"iss":"tasks.org","exp":$exp}""".toByteArray())
        val signed = "$header.$payload"
        return "$signed.${encode(rawSignature(signed, key))}"
    }

    private fun encode(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun rawSignature(signed: String, key: PrivateKey): ByteArray {
        val der = Signature.getInstance("SHA256withECDSA").run {
            initSign(key)
            update(signed.toByteArray(Charsets.US_ASCII))
            sign()
        }
        var offset = 2
        val rLength = der[offset + 1].toInt()
        val r = der.copyOfRange(offset + 2, offset + 2 + rLength).trimmed()
        offset += 2 + rLength
        val sLength = der[offset + 1].toInt()
        val s = der.copyOfRange(offset + 2, offset + 2 + sLength).trimmed()
        return ByteArray(64).also {
            r.copyInto(it, 32 - r.size)
            s.copyInto(it, 64 - s.size)
        }
    }

    private fun ByteArray.trimmed(): ByteArray {
        var start = 0
        while (start < size - 1 && this[start] == 0.toByte()) start++
        return copyOfRange(start, size)
    }
}
