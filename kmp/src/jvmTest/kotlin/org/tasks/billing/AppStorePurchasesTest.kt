package org.tasks.billing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.tasks.InMemoryDataStore
import org.tasks.auth.HeldPurchaseClaim
import org.tasks.auth.PurchaseClaim
import org.tasks.auth.PurchaseClaims
import org.tasks.caldav.AppleSubscriptionResult
import org.tasks.caldav.CaldavClientFactory
import org.tasks.caldav.StripeSubscriptionResult
import org.tasks.caldav.TasksAccountClient
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.caldav.TasksAccountResponse
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.preferences.TasksPreferences

class AppStorePurchasesTest {
    private val now = 1_800_000_000_000L
    private val tasksAccount = CaldavAccount(
        id = 7,
        uuid = "tasks-1",
        username = "alice",
        password = "s3cret",
        url = "https://caldav.example.com/caldav/alice/",
        accountType = CaldavAccount.TYPE_TASKS,
    )
    private var accounts = listOf(tasksAccount)
    private var databaseFails = false
    private var errorWriteFails = false
    private val watchedAccounts = MutableStateFlow(listOf(tasksAccount))
    private val errors = mutableListOf<Pair<Long, String?>>()
    private val caldavDao = mock<CaldavDao> {
        onBlocking { getAccounts() } doAnswer {
            if (databaseFails) throw IllegalStateException("database busy") else accounts
        }
        on { watchAccounts() } doAnswer { watchedAccounts }
        onBlocking { setError(org.mockito.kotlin.any(), org.mockito.kotlin.anyOrNull()) } doAnswer {
            if (errorWriteFails) throw IllegalStateException("database busy")
            errors.add(it.getArgument<Long>(0) to it.getArgument<String?>(1))
            Unit
        }
    }

    private val claimed = mutableListOf<String>()
    private val credentialClaims = mutableListOf<Pair<String, String>>()
    private var claimResult: AppleSubscriptionResult = AppleSubscriptionResult.Claimed
    private val accountClient = object : TasksAccountClient {
        override suspend fun generateNewPassword(description: String?) = null
        override suspend fun deletePassword(id: Int) = Unit
        override suspend fun registerPushToken(token: String, provider: String?) = Unit
        override suspend fun unregisterPushToken(token: String) = Unit
        override suspend fun getAccount(): String? = null
        override suspend fun regenerateInboundEmail() = null
        override suspend fun setInboundCalendar(calendar: String?) = null
        override suspend fun claimStripeSubscription(purchaseJwt: String) =
            StripeSubscriptionResult.Failed
        override suspend fun deleteAccount(confirm: String) = false
        override suspend fun claimAppleSubscription(signedTransaction: String): AppleSubscriptionResult {
            claimed.add(signedTransaction)
            return claimResult
        }
        override fun close() = Unit
    }
    private val clientFactory = object : CaldavClientFactory {
        override suspend fun forUrl(url: String?, username: String?, password: String?) =
            throw UnsupportedOperationException()
        override suspend fun forAccount(account: CaldavAccount, url: String?) =
            throw UnsupportedOperationException()
        override suspend fun forTasksAccount(account: CaldavAccount) = accountClient
        override suspend fun forTasksCredentials(username: String, token: String): TasksAccountClient {
            credentialClaims.add(username to token)
            return accountClient
        }
    }

    private val store = FakeAppStore()
    private val tasksPreferences = TasksPreferences(InMemoryDataStore())
    private val subscribed = mutableListOf<AppStoreTransaction>()

    private fun purchases(
        accountData: TasksAccountDataRepository? = null,
        now: () -> Long = { this.now },
    ) = AppStorePurchases(
        client = store,
        tasksPreferences = tasksPreferences,
        json = Json,
        caldavDao = caldavDao,
        clientFactory = clientFactory,
        accountData = accountData,
        onSubscribed = { subscribed.add(it) },
        now = now,
    )

    @Test
    fun aPurchaseIsClaimedWithItsSignedTransaction() = runBlocking {
        val purchases = purchases()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30", jws = "jws-1"))

        purchases.purchase("annual_30")

        assertEquals(listOf("jws-1"), claimed)
        assertEquals("annual_30", purchases.current?.productId)
        assertEquals(listOf("annual_30"), subscribed.map { it.productId })
    }

    @Test
    fun aPurchaseWhileSignedOutStillUnlocks() = runBlocking {
        accounts = emptyList()
        val purchases = purchases()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_05"))

        purchases.purchase("annual_05")

        assertTrue(claimed.isEmpty())
        assertEquals("annual_05", purchases.subscription.first()?.productId)
    }

    @Test
    fun aSubscriptionFundingAnotherAccountMarksThisOne() = runBlocking {
        claimResult = AppleSubscriptionResult.TokenInUse("b**@e**.com")
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))

        purchases().purchase("annual_30")

        assertEquals(
            listOf(7L to "${CaldavAccount.ERROR_PURCHASE_TOKEN_IN_USE}b**@e**.com"),
            errors,
        )
        assertTrue(subscribed.isEmpty())
    }

    @Test
    fun aFailedClaimIsRetriedAtTheNextLaunch() = runTest {
        claimResult = AppleSubscriptionResult.Failed
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30", jws = "jws-1"))
        purchases().purchase("annual_30")
        claimResult = AppleSubscriptionResult.Claimed

        purchases().claimOnSignIn(backgroundScope)
        runCurrent()

        assertEquals(listOf("jws-1", "jws-1"), claimed)
    }

    @Test
    fun aLaunchDoesNotClaimWhatTheAccountAlreadyHolds() = runTest {
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        purchases().refresh()
        claimed.clear()

        purchases(heldByAccount()).claimOnSignIn(backgroundScope)
        runCurrent()

        assertTrue(claimed.isEmpty())
    }

    @Test
    fun aStoredSubscriptionIsNotClaimedAgainByARefresh() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        purchases().refresh()

        purchases().refresh()

        assertEquals(listOf("jws-1"), claimed)
    }

    @Test
    fun signingInToAnotherAccountClaimsForIt() = runTest {
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        val purchases = purchases()
        purchases.refresh()
        purchases.claimOnSignIn(backgroundScope)
        runCurrent()

        val other = tasksAccount.copy(uuid = "tasks-2")
        accounts = listOf(other)
        watchedAccounts.value = listOf(other)
        runCurrent()

        assertEquals(listOf("jws-1", "jws-1", "jws-1"), claimed)
    }

    @Test
    fun paymentRequiredClaimsTheHeldSubscription() = runTest {
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        val purchases = purchases(heldByAccount())
        purchases.refresh()
        claimed.clear()

        assertEquals(PaymentRequiredOutcome.Claimed, purchases.claimForPaymentRequired())
        assertEquals(listOf("jws-1"), claimed)
    }

    @Test
    fun paymentRequiredBelowTheCloudFloorIsNotClaimed() = runTest {
        store.entitlements = listOf(transaction("annual_05", jws = "jws-1"))
        val purchases = purchases(heldByAccount())
        purchases.refresh()
        claimed.clear()

        assertEquals(PaymentRequiredOutcome.NotClaimed, purchases.claimForPaymentRequired())
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun aPurchaseSurvivesTheAccountFailingToLoadAfterTheClaim() = runBlocking {
        val accountData = mock<TasksAccountDataRepository> {
            onBlocking { fetchAndCache(org.mockito.kotlin.any<CaldavAccount>()) } doAnswer {
                throw java.io.IOException("timeout")
            }
        }
        val purchases = purchases(accountData)
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))

        val result = purchases.purchase("annual_30")

        assertTrue(result is AppStorePurchaseResult.Purchased)
        assertEquals(listOf("annual_30"), subscribed.map { it.productId })
    }

    @Test
    fun aPurchaseSurvivesTheAccountFailingToRecordTheClaim() = runBlocking {
        claimResult = AppleSubscriptionResult.TokenInUse("b**@e**.com")
        errorWriteFails = true
        val purchases = purchases()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))

        val result = purchases.purchase("annual_30")

        assertTrue(result is AppStorePurchaseResult.Purchased)
        assertEquals("annual_30", purchases.current?.productId)
    }

    @Test
    fun aPurchaseSurvivesTheAccountFailingToLoad() = runBlocking {
        databaseFails = true
        val purchases = purchases()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))

        val result = purchases.purchase("annual_30")

        assertTrue(result is AppStorePurchaseResult.Purchased)
        assertEquals("annual_30", purchases.current?.productId)
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun aRefreshThatStartedBeforeAPurchaseDoesNotUndoIt() = runBlocking {
        val purchases = purchases()
        val entitlementsRead = CompletableDeferred<Unit>()
        val answer = CompletableDeferred<List<AppStoreTransaction>>()
        store.entitlementsGate = {
            entitlementsRead.complete(Unit)
            answer.await()
        }
        val refresh = async(Dispatchers.Default) { purchases.refresh() }
        entitlementsRead.await()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))
        val purchase = async(Dispatchers.Default) { purchases.purchase("annual_30") }
        withTimeoutOrNull(200) { purchase.await() }
        answer.complete(emptyList())

        refresh.await()
        purchase.await()

        assertEquals("annual_30", purchases.current?.productId)
    }

    @Test
    fun aPurchaseOverAnExpiredRememberedSubscriptionClaimsTheNewOne() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", id = "100", expiresAt = now - 1))
        purchases().refresh()
        claimed.clear()
        store.entitlements = emptyList()
        val relaunched = purchases()
        relaunched.load()
        store.purchaseResult = AppStorePurchaseResult.Purchased(
            transaction("monthly_03", id = "200", jws = "jws-monthly")
        )

        relaunched.purchase("monthly_03")

        assertEquals(listOf("jws-monthly"), claimed)
        assertEquals("monthly_03", relaunched.current?.productId)
    }

    @Test
    fun aRenewalAfterTheRememberedCopyExpiredIsNotANewSubscription() = runBlocking {
        store.entitlements = listOf(transaction("monthly_03", jws = "jws-1", expiresAt = now - 1))
        purchases().refresh()
        store.entitlements = listOf(transaction("monthly_03", jws = "jws-2", expiresAt = now + YEAR))
        val relaunched = purchases()
        relaunched.load()

        relaunched.refresh(announce = true)

        assertEquals(listOf("jws-1"), claimed)
        assertTrue(subscribed.isEmpty())
    }

    @Test
    fun aRenewalSeenBeforeTheStoredCopyIsReadIsNotANewSubscription() = runBlocking {
        store.entitlements = listOf(transaction("monthly_03", jws = "jws-1"))
        purchases().refresh()
        store.entitlements = listOf(transaction("monthly_03", jws = "jws-2", expiresAt = now + YEAR))

        purchases().refresh(announce = true)

        assertTrue(subscribed.isEmpty())
    }

    @Test
    fun aSubscriptionFromAnotherDeviceIsAnnounced() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30"))

        purchases.refresh(announce = true)

        assertEquals(listOf("annual_30"), subscribed.map { it.productId })
    }

    @Test
    fun aRememberedSubscriptionStopsUnlockingWhenItExpires() = runTest {
        store.entitlements = listOf(transaction("annual_30", expiresAt = now + 1_000))
        purchases().refresh()
        val start = testScheduler.currentTime
        val relaunched = purchases(now = { now + testScheduler.currentTime - start })
        relaunched.load()
        val seen = mutableListOf<String?>()
        val collector = launch { relaunched.subscription.collect { seen.add(it?.productId) } }
        runCurrent()

        advanceTimeBy(1_001)

        assertEquals(listOf("annual_30", null), seen)
        collector.cancel()
    }

    @Test
    fun anOwnSubscriptionIsClaimedUnderAFamilySharedOne() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(
            transaction("annual_50", id = "100", jws = "jws-family", familyShared = true),
            transaction("annual_30", id = "200", jws = "jws-own"),
        )

        purchases.refresh()

        assertEquals(listOf("jws-own"), claimed)
    }

    @Test
    fun aRenewalOfTheSameSubscriptionIsNotClaimedAgain() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        purchases.refresh()
        store.entitlements = listOf(transaction("annual_30", jws = "jws-2", expiresAt = now + 2 * YEAR))

        purchases.refresh()

        assertEquals(listOf("jws-1"), claimed)
    }

    @Test
    fun aSupporterTierIsNotClaimedButItsUpgradeIs() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_10", jws = "jws-1"))
        purchases.refresh()
        store.entitlements = listOf(transaction("annual_30", jws = "jws-2"))

        purchases.refresh()

        assertEquals(listOf("jws-2"), claimed)
    }

    @Test
    fun anOwnSubscriptionOutranksAFamilySharedOne() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(
            transaction("annual_30", id = "100", familyShared = true),
            transaction("annual_30", id = "200"),
        )

        purchases.refresh()

        assertEquals("200", purchases.current?.originalTransactionId)
    }

    @Test
    fun aRejectedPasswordAsksTheAccountToSignInAgain() = runBlocking {
        claimResult = AppleSubscriptionResult.Unauthorized
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))

        purchases().purchase("annual_30")

        assertEquals(listOf(7L to CaldavAccount.ERROR_UNAUTHORIZED), errors)
    }

    @Test
    fun theLastKnownSubscriptionUnlocksBeforeStoreKitAnswers() = runBlocking {
        store.entitlements = listOf(transaction("annual_30"))
        purchases().refresh()

        val relaunched = purchases()
        relaunched.load()

        assertEquals("annual_30", relaunched.current?.productId)
    }

    @Test
    fun aRememberedSubscriptionThatHasExpiredDoesNotUnlock() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", expiresAt = now - 1))
        purchases().refresh()

        val relaunched = purchases()
        relaunched.load()

        assertNull(relaunched.current)
    }

    @Test
    fun storeKitDecidesWhatIsCurrentEvenPastTheExpiry() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30", expiresAt = now - 1))

        purchases.refresh()

        assertEquals("annual_30", purchases.current?.productId)
    }

    @Test
    fun aRevokedSubscriptionIsDropped() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30"))
        purchases.refresh()
        store.entitlements = emptyList()

        purchases.refresh()

        assertNull(purchases.current)
    }

    @Test
    fun signingInClaimsWithTheNewCredentials() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        accounts = emptyList()
        purchases.refresh()

        assertEquals(HeldPurchaseClaim.Claimed, purchases.claimHeldPurchase("bob", "token"))
        assertEquals(listOf("bob" to "token"), credentialClaims)
        assertEquals(listOf("jws-1"), claimed)
    }

    @Test
    fun signingInToAnotherAccountThanTheOneItFundsIsRefused() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30"))
        accounts = emptyList()
        purchases.refresh()
        claimResult = AppleSubscriptionResult.TokenInUse("b**@e**.com")

        assertEquals(
            HeldPurchaseClaim.CoveringAnotherAccount("b**@e**.com"),
            purchases.claimHeldPurchase("bob", "token"),
        )
    }

    @Test
    fun signingInWithoutASubscriptionClaimsNothing() = runBlocking {
        assertEquals(HeldPurchaseClaim.NotClaimed, purchases().claimHeldPurchase("bob", "token"))
        assertTrue(credentialClaims.isEmpty())
    }

    @Test
    fun aClaimThatFundsTheNewAccountWinsOverOneFundingAnother() = runBlocking {
        val claims = PurchaseClaims(
            listOf(
                PurchaseClaim { _, _ -> HeldPurchaseClaim.CoveringAnotherAccount("b**@e**.com") },
                PurchaseClaim { _, _ -> HeldPurchaseClaim.Claimed },
            )
        )

        assertEquals(HeldPurchaseClaim.Claimed, claims.claimHeldPurchase("bob", "token"))
    }

    @Test
    fun aSignInFundedByNothingNamesTheAccountItsPurchaseFunds() = runBlocking {
        val claims = PurchaseClaims(
            listOf(
                PurchaseClaim { _, _ -> HeldPurchaseClaim.NotClaimed },
                PurchaseClaim { _, _ -> HeldPurchaseClaim.CoveringAnotherAccount("b**@e**.com") },
            )
        )

        assertEquals(
            HeldPurchaseClaim.CoveringAnotherAccount("b**@e**.com"),
            claims.claimHeldPurchase("bob", "token"),
        )
    }

    @Test
    fun aClaimThatThrowsDoesNotStopTheNextOne() = runBlocking {
        val claims = PurchaseClaims(
            listOf(
                PurchaseClaim { _, _ -> throw IllegalStateException("corrupt") },
                PurchaseClaim { _, _ -> HeldPurchaseClaim.Claimed },
            )
        )

        assertEquals(HeldPurchaseClaim.Claimed, claims.claimHeldPurchase("bob", "token"))
    }

    private fun heldByAccount() = mock<TasksAccountDataRepository> {
        onBlocking { getAccountResponse() } doAnswer {
            TasksAccountResponse(
                subscriptions = listOf(
                    TasksAccountResponse.SubscriptionSource(
                        provider = TasksAccountResponse.PROVIDER_APPLE,
                        product = "annual_30",
                    )
                )
            )
        }
    }

    private fun transaction(
        productId: String,
        id: String = "1000",
        jws: String = "jws",
        expiresAt: Long = now + YEAR,
        familyShared: Boolean = false,
    ) = AppStoreTransaction(
        productId = productId,
        originalTransactionId = id,
        expiresAt = expiresAt,
        signedTransaction = jws,
        familyShared = familyShared,
    )

    private class FakeAppStore : AppStoreClient {
        var products: List<AppStoreProduct> = emptyList()
        var purchaseResult: AppStorePurchaseResult = AppStorePurchaseResult.Cancelled
        var entitlements: List<AppStoreTransaction> = emptyList()
        var syncError: String? = null
        var entitlementsGate: (suspend () -> List<AppStoreTransaction>)? = null

        override suspend fun products(ids: List<String>) = products.filter { it.id in ids }

        override suspend fun purchase(productId: String) = purchaseResult

        override suspend fun currentEntitlements() = entitlementsGate?.invoke() ?: entitlements

        override suspend fun sync() {
            syncError?.let { throw AppStoreException(it) }
        }

        override fun listen(onUpdate: () -> Unit) {}
    }

    companion object {
        private const val YEAR = 365L * 24 * 60 * 60 * 1000
    }
}
