package org.tasks.billing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.tasks.kmp.formatCurrency
import org.tasks.preferences.TasksPreferences
import org.tasks.security.Encryption
import java.io.IOException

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
    private val errors = mutableListOf<Pair<Long, String?>>()
    private val caldavDao = mock<CaldavDao> {
        onBlocking { getAccounts() } doAnswer { accounts }
        onBlocking { setError(org.mockito.kotlin.any(), org.mockito.kotlin.anyOrNull()) } doAnswer {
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
    private val dataStore = InMemoryDataStore()
    private var readFails = false
    private val tasksPreferences = TasksPreferences(object : DataStore<Preferences> by dataStore {
        override val data: Flow<Preferences>
            get() = if (readFails) flow { throw IOException("corrupt") } else dataStore.data
    })
    private var decryptFails = false
    private val encryption = object : Encryption {
        override suspend fun encrypt(text: String) = "enc:" + text.reversed()
        override suspend fun decrypt(text: String?) =
            if (decryptFails) null else text?.removePrefix("enc:")?.reversed()
    }
    private val subscribed = mutableListOf<AppStoreTransaction>()

    private fun purchases(
        accountData: TasksAccountDataRepository? = null,
        now: () -> Long = { this.now },
    ) = AppStorePurchases(
        client = store,
        tasksPreferences = tasksPreferences,
        encryption = encryption,
        json = Json,
        caldavDao = caldavDao,
        clientFactory = clientFactory,
        accountData = accountData,
        onSubscribed = { subscribed.add(it) },
        now = now,
    )

    @Test
    fun aPurchaseIsAnnouncedWithoutClaiming() = runBlocking {
        val purchases = purchases()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30", jws = "jws-1"))

        purchases.purchase("annual_30")

        assertTrue(claimed.isEmpty())
        assertEquals("annual_30", purchases.current?.productId)
        assertEquals(listOf("annual_30"), subscribed.map { it.productId })
    }

    @Test
    fun aDowngradeKeepsThePlanThatIsPaidFor() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", jws = "jws-cloud"))
        val purchases = purchases()
        purchases.refresh()
        store.changesAtRenewal = true
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_05", jws = "jws-supporter"))
        store.entitlements = listOf(transaction("annual_30", jws = "jws-cloud", renewsTo = "annual_05"))

        purchases.purchase("annual_05")

        val current = purchases.current
        assertEquals("annual_30", current?.productId)
        assertTrue(current!!.changesAtRenewal)
        assertTrue(subscribed.isEmpty())
    }

    @Test
    fun anUpgradeTakesEffectAtOnce() = runBlocking {
        store.entitlements = listOf(transaction("annual_05", jws = "jws-supporter"))
        val purchases = purchases()
        purchases.refresh()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30", jws = "jws-cloud"))

        purchases.purchase("annual_30")

        assertEquals("annual_30", purchases.current?.productId)
        assertEquals(listOf("annual_30"), subscribed.map { it.productId })
    }

    @Test
    fun aPurchaseTheEntitlementsHaveNotCaughtUpWithIsKept() = runBlocking {
        val purchases = purchases()
        store.changesAtRenewal = true
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))

        purchases.purchase("annual_30")

        assertEquals("annual_30", purchases.current?.productId)
    }

    @Test
    fun aPurchaseIsKeptAndAnnouncedWhenStoreKitCannotBeReadAfterIt() = runBlocking {
        val purchases = purchases()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))
        store.entitlementsError = AppStoreException("unavailable")

        purchases.purchase("annual_30")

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
    fun paymentRequiredClaimsTheHeldSubscription() = runTest {
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        val purchases = purchases(heldByAccount())

        assertEquals(PaymentRequiredOutcome.Claimed, purchases.claimForPaymentRequired())
        assertEquals(listOf("jws-1"), claimed)
    }

    @Test
    fun paymentRequiredBelowTheCloudFloorIsNotClaimed() = runTest {
        store.entitlements = listOf(transaction("annual_05", jws = "jws-1"))
        val purchases = purchases(heldByAccount())

        assertEquals(PaymentRequiredOutcome.NotClaimed, purchases.claimForPaymentRequired())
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
    fun aPurchaseOverAnExpiredRememberedSubscriptionAnnouncesTheNewOne() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", id = "100", expiresAt = now - 1))
        purchases().refresh()
        store.entitlements = emptyList()
        val relaunched = purchases()
        relaunched.load()
        store.purchaseResult = AppStorePurchaseResult.Purchased(
            transaction("monthly_03", id = "200", jws = "jws-monthly")
        )

        relaunched.purchase("monthly_03")

        assertEquals(listOf("monthly_03"), subscribed.map { it.productId })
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
    fun aSubscriptionThatArrivesAsATransactionUpdateIsNotAnnounced() = runTest {
        val purchases = purchases()
        purchases.start(backgroundScope)
        runCurrent()
        store.entitlements = listOf(transaction("annual_30"))

        store.update()
        runCurrent()

        assertEquals("annual_30", purchases.current?.productId)
        assertTrue(subscribed.isEmpty())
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
    fun paymentRequiredClaimsAnOwnSubscriptionUnderAFamilySharedOne() = runBlocking {
        store.entitlements = listOf(
            transaction("annual_50", id = "100", jws = "jws-family", familyShared = true),
            transaction("annual_30", id = "200", jws = "jws-own"),
        )

        assertEquals(PaymentRequiredOutcome.Claimed, purchases().claimForPaymentRequired())
        assertEquals(listOf("jws-own"), claimed)
    }

    @Test
    fun paymentRequiredDoesNotClaimAFamilySharedSubscription() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", familyShared = true))

        assertEquals(PaymentRequiredOutcome.NotClaimed, purchases().claimForPaymentRequired())
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun paymentRequiredReadsASubscriptionBoughtElsewhere() = runBlocking {
        val purchases = purchases()
        purchases.refresh()
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))

        assertEquals(PaymentRequiredOutcome.Claimed, purchases.claimForPaymentRequired())
        assertEquals(listOf("jws-1"), claimed)
    }

    @Test
    fun paymentRequiredFallsBackToTheStoredSubscription() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        purchases().refresh()
        store.entitlementsError = IOException("StoreKit unavailable")

        assertEquals(PaymentRequiredOutcome.Claimed, purchases().claimForPaymentRequired())
        assertEquals(listOf("jws-1"), claimed)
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
    fun restoringNothingSaysSo() = runBlocking {
        assertEquals(AppStoreRestoreOutcome.NothingToRestore, purchases().restore())
    }

    @Test
    fun aFailedSyncIsAFailedRestore() = runBlocking {
        store.syncError = "Cannot connect to iTunes Store"

        assertEquals(
            AppStoreRestoreOutcome.Failed("Cannot connect to iTunes Store"),
            purchases().restore(),
        )
    }

    @Test
    fun aRestoreBelowTheCloudFloorAsksForAnUpgrade() = runBlocking {
        store.entitlements = listOf(transaction("annual_05"))

        assertEquals(AppStoreRestoreOutcome.NeedsUpgrade, purchases().restore())
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun aSupporterTierRestoresWhenCloudIsNotRequired() = runBlocking {
        store.entitlements = listOf(transaction("annual_05"))

        assertEquals(AppStoreRestoreOutcome.Restored, purchases().restore(requireCloud = false))
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun aFamilySharedSubscriptionRestoresWhenCloudIsNotRequired() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", familyShared = true))

        assertEquals(AppStoreRestoreOutcome.Restored, purchases().restore(requireCloud = false))
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun aFamilySharedSubscriptionDoesNotReachTheCloud() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", familyShared = true))

        assertEquals(AppStoreRestoreOutcome.NeedsUpgrade, purchases().restore())
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun aFamilySharedSubscriptionUnlocksWithoutTheCloudTier() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30", familyShared = true))

        purchases.refresh()

        val info = AppStoreSubscriptionProvider(purchases, store).current
        assertEquals("annual_30", info?.sku)
        assertFalse(info!!.isTasksSubscription)
        assertTrue(info.familyShared)
    }

    @Test
    fun theHeldSubscriptionIsPricedByTheAppStore() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30"))
        store.products = listOf(AppStoreProduct("annual_30", "$29.99", 2999, "USD"))
        purchases.refresh()

        assertEquals("$29.99", AppStoreSubscriptionProvider(purchases, store).getFormattedPrice("annual_30"))
    }

    @Test
    fun aPlanThatIsNotHeldHereIsNotPricedByTheAppStore() = runBlocking {
        val purchases = purchases()
        store.products = listOf(AppStoreProduct("annual_30", "$29.99", 2999, "USD"))
        purchases.refresh()

        assertNull(AppStoreSubscriptionProvider(purchases, store).getFormattedPrice("annual_30"))
    }

    @Test
    fun aFamilySharedSubscriptionIsNotPricedByTheAppStore() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30", familyShared = true))
        store.products = listOf(AppStoreProduct("annual_30", "$29.99", 2999, "USD"))
        purchases.refresh()

        assertNull(AppStoreSubscriptionProvider(purchases, store).getFormattedPrice("annual_30"))
    }

    @Test
    fun anOwnSubscriptionIsNotFamilyShared() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30"))

        purchases.refresh()

        assertFalse(AppStoreSubscriptionProvider(purchases, store).current!!.familyShared)
    }

    @Test
    fun anOwnSupporterTierOutranksAFamilySharedCloudTier() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(
            transaction("annual_30", id = "100", familyShared = true),
            transaction("annual_05", id = "200"),
        )

        purchases.refresh()

        assertEquals("200", purchases.current?.originalTransactionId)
    }

    @Test
    fun aFamilySharedSubscriptionIsNotAnnounced() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30", familyShared = true))

        purchases.refresh(announce = true)

        assertTrue(subscribed.isEmpty())
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun restoringDoesNotClaimForTheCloud() = runBlocking {
        store.entitlements = listOf(transaction("annual_30"))

        assertEquals(AppStoreRestoreOutcome.Restored, purchases().restore())
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun restoringDoesNotStartCloudOnboarding() = runBlocking {
        store.entitlements = listOf(transaction("annual_30"))

        assertEquals(AppStoreRestoreOutcome.Restored, purchases().restore())
        assertTrue(subscribed.isEmpty())
    }

    @Test
    fun cancellingTheAppleAccountPromptCancelsTheRestore() = runBlocking {
        store.syncCancelled = true
        store.entitlements = listOf(transaction("annual_30"))

        assertEquals(AppStoreRestoreOutcome.Cancelled, purchases().restore())
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun aRejectedPasswordAsksTheAccountToSignInAgain() = runBlocking {
        claimResult = AppleSubscriptionResult.Unauthorized
        store.entitlements = listOf(transaction("annual_30"))

        purchases().claimForPaymentRequired()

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

    @Test
    fun signingInToAnAccountAlreadyCoveredStillClaims() = runBlocking {
        val coveredByEveryProvider = TasksAccountResponse(
            subscriptions = listOf("stripe", "play", "apple", "github_sponsor").map {
                TasksAccountResponse.SubscriptionSource(provider = it, isActive = true)
            }
        )
        val purchases = purchases(
            mock<TasksAccountDataRepository> {
                onBlocking { getAccountResponse() } doAnswer { coveredByEveryProvider }
            }
        )
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        accounts = emptyList()
        purchases.refresh()
        claimResult = AppleSubscriptionResult.TokenInUse("b**@e**.com")

        assertEquals(
            HeldPurchaseClaim.CoveringAnotherAccount("b**@e**.com"),
            purchases.claimHeldPurchase("bob", "token"),
        )
        assertEquals(listOf("jws-1"), claimed)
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

    @Test
    fun theSignedTransactionIsNotStoredInTheClear() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", jws = "jws-secret"))

        purchases().refresh()

        val stored = tasksPreferences.get(TasksPreferences.appStoreTransactions, "")
        assertTrue(stored.isNotBlank())
        assertFalse(stored.contains("jws-secret"))
    }

    @Test
    fun storedTransactionsThatCannotBeDecryptedAreIgnored() = runBlocking {
        store.entitlements = listOf(transaction("annual_30"))
        purchases().refresh()
        decryptFails = true

        val relaunched = purchases()
        relaunched.load()

        assertNull(relaunched.current)
    }

    @Test
    fun aFailedReadDoesNotStopTheStart() = runTest {
        store.entitlements = listOf(transaction("annual_30"))
        purchases().refresh()
        readFails = true
        val relaunched = purchases()

        relaunched.start(backgroundScope)
        runCurrent()

        assertEquals("annual_30", relaunched.current?.productId)
    }

    @Test
    fun switchingBetweenCloudPlansIsNotANewSubscription() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_30", jws = "jws-1"))
        purchases.refresh(announce = true)
        store.entitlements = listOf(transaction("monthly_03", jws = "jws-2"))

        purchases.refresh(announce = true)

        assertEquals(listOf("annual_30"), subscribed.map { it.productId })
    }

    @Test
    fun upgradingIntoCloudIsAnnounced() = runBlocking {
        val purchases = purchases()
        store.entitlements = listOf(transaction("annual_05", jws = "jws-1"))
        purchases.refresh(announce = true)
        store.entitlements = listOf(transaction("annual_30", jws = "jws-2"))

        purchases.refresh(announce = true)

        assertEquals(listOf("annual_05", "annual_30"), subscribed.map { it.productId })
        assertTrue(claimed.isEmpty())
    }

    @Test
    fun syncWaitsForStoreKitWhenTheRememberedSubscriptionHasExpired() = runBlocking {
        store.entitlements = listOf(transaction("annual_30", expiresAt = now - 1))
        purchases().refresh()
        val relaunched = purchases()
        store.entitlements = listOf(transaction("annual_30", expiresAt = now + YEAR))

        val verified = AppStoreSubscriptionProvider(relaunched, store).awaitVerification()

        assertTrue(verified)
        assertEquals("annual_30", relaunched.current?.productId)
    }

    @Test
    fun syncDoesNotWaitForStoreKitWhenTheRememberedSubscriptionIsCurrent() = runBlocking {
        store.entitlements = listOf(transaction("annual_30"))
        purchases().refresh()
        val relaunched = purchases()
        store.entitlementsError = AppStoreException("unavailable")

        assertTrue(AppStoreSubscriptionProvider(relaunched, store).awaitVerification())
        assertEquals("annual_30", relaunched.current?.productId)
    }

    @Test
    fun syncIsUnverifiedWhenStoreKitFails() = runBlocking {
        store.entitlementsError = AppStoreException("unavailable")

        assertFalse(AppStoreSubscriptionProvider(purchases(), store).awaitVerification())
    }

    @Test
    fun syncStopsWaitingForStoreKitAfterTheTimeout() = runTest {
        store.entitlementsGate = { awaitCancellation() }
        val provider = AppStoreSubscriptionProvider(purchases(), store, verifyTimeoutMillis = 1_000)

        assertFalse(provider.awaitVerification())
    }

    @Test
    fun anAnnualPlanShowsItsMonthlyPrice() {
        val option = AppStoreProduct("annual_30", "$29.99", 2999, "USD").toBillingOption()

        assertEquals(
            formatCurrency(250, 2, "USD", roundUp = true, languageTag = null),
            option.formattedMonthlyPrice,
        )
    }

    @Test
    fun aZeroDecimalCurrencyShowsItsMonthlyPrice() {
        val option = AppStoreProduct("annual_30", "¥3,000", 300_000, "JPY").toBillingOption()

        assertEquals(
            formatCurrency(250, 0, "JPY", roundUp = true, languageTag = null),
            option.formattedMonthlyPrice,
        )
    }

    private fun transaction(
        productId: String,
        id: String = "1000",
        jws: String = "jws",
        expiresAt: Long = now + YEAR,
        familyShared: Boolean = false,
        renewsTo: String? = null,
    ) = AppStoreTransaction(
        productId = productId,
        originalTransactionId = id,
        expiresAt = expiresAt,
        signedTransaction = jws,
        familyShared = familyShared,
        renewsTo = renewsTo,
    )

    private class FakeAppStore : AppStoreClient {
        var products: List<AppStoreProduct> = emptyList()
        var purchaseResult: AppStorePurchaseResult = AppStorePurchaseResult.Cancelled
        var entitlements: List<AppStoreTransaction> = emptyList()
        var syncError: String? = null
        var syncCancelled = false
        var entitlementsGate: (suspend () -> List<AppStoreTransaction>)? = null
        var entitlementsError: Exception? = null
        var changesAtRenewal = false

        override suspend fun products(ids: List<String>) = products.filter { it.id in ids }

        override suspend fun purchase(productId: String): AppStorePurchaseResult {
            val result = purchaseResult
            if (result is AppStorePurchaseResult.Purchased && !changesAtRenewal) {
                val bought = result.transaction
                entitlements = entitlements.filterNot { it.originalTransactionId == bought.originalTransactionId } + bought
            }
            return result
        }

        override suspend fun currentEntitlements(): List<AppStoreTransaction> {
            entitlementsError?.let { throw it }
            return entitlementsGate?.invoke() ?: entitlements
        }

        override suspend fun sync(): Boolean {
            syncError?.let { throw AppStoreException(it) }
            return !syncCancelled
        }

        private var onUpdate: () -> Unit = {}

        fun update() = onUpdate()

        override fun listen(onUpdate: () -> Unit) {
            this.onUpdate = onUpdate
        }
    }

    companion object {
        private const val YEAR = 365L * 24 * 60 * 60 * 1000
    }
}
