package org.tasks.billing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.tasks.InMemoryDataStore
import org.tasks.analytics.AnalyticsEvents
import org.tasks.analytics.Reporting
import org.tasks.caldav.CaldavClientFactory
import org.tasks.data.dao.CaldavDao
import org.tasks.preferences.TasksPreferences
import org.tasks.security.Encryption
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AppStoreCheckoutViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = FakeStore()
    private val caldavDao = mock<CaldavDao>()
    private val dataStore = InMemoryDataStore()
    private var readFails = false
    private val purchasesPreferences = TasksPreferences(object : DataStore<Preferences> by dataStore {
        override val data: Flow<Preferences>
            get() = if (readFails) flow { throw IOException("corrupt") } else dataStore.data
    })
    private val encryption = object : Encryption {
        override suspend fun encrypt(text: String) = text
        override suspend fun decrypt(text: String?) = text
    }
    private val subscribed = mutableListOf<String>()
    private val purchases = AppStorePurchases(
        client = store,
        tasksPreferences = purchasesPreferences,
        encryption = encryption,
        json = Json,
        caldavDao = caldavDao,
        clientFactory = mock<CaldavClientFactory>(),
        onSubscribed = { subscribed.add(it.productId) },
    )
    private var openedSubscriptions = 0
    private val events = mutableListOf<Map<String, Any>>()
    private val reporting = object : Reporting {
        override val tasksPreferences = TasksPreferences(InMemoryDataStore())
        override val analyticsEnabled = true
        override fun logEvent(event: String, vararg params: Pair<String, Any>) {
            if (event == AnalyticsEvents.BILLING_FLOW_RESULT) {
                events.add(params.toMap())
            }
        }
        override fun addTask(source: String) = Unit
        override fun completeTask(source: String) = Unit
        override fun setSku(sku: String?) = Unit
        override fun reportException(t: Throwable, fatal: Boolean) = Unit
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun theCatalogIsLoadedFromTheAppStore() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.viewState.value
        assertFalse(state.loadingPrices)
        assertEquals("annual_30", state.catalog.cloudAnnual?.sku)
        assertEquals(7, state.catalog.cloudAnnual?.trialDays)
        assertEquals("$29.99", state.catalog.cloudAnnual?.formattedPrice)
        assertEquals("monthly_03", state.catalog.cloudMonthly?.sku)
        assertEquals(listOf("annual_05", "annual_10"), state.catalog.supporterRungs.map { it.sku })
        assertEquals(SubscriptionSkus.STORE_CATALOG, store.requested)
    }

    @Test
    fun aPurchaseFinishesThePaywall() = runTest(dispatcher) {
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()

        val state = viewModel.viewState.value
        assertTrue(state.purchased)
        assertEquals("annual_30", state.currentSku)
        assertNull(state.busySku)
    }

    @Test
    fun aPurchaseAwaitingApprovalLeavesThePromptToIos() = runTest(dispatcher) {
        store.purchaseResult = AppStorePurchaseResult.Pending
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()

        assertFalse(viewModel.viewState.value.failed)
        assertFalse(viewModel.viewState.value.purchased)
        assertEquals(AnalyticsEvents.BillingFlow.PENDING, events.last()[AnalyticsEvents.PARAM_STATE])
    }

    @Test
    fun aRenewingPlanCannotBeBoughtAgain() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30"))
        val viewModel = viewModel()
        advanceUntilIdle()
        val state = viewModel.viewState.value

        assertFalse(state.toStoreBilling(suggestedPrice = null) {}.selectable(state.catalog.cloudAnnual))
    }

    @Test
    fun aFamilySharedPlanCanBeBoughtForYourself() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30", familyShared = true))
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30", id = "2000"))
        val viewModel = viewModel()
        advanceUntilIdle()

        assertNull(viewModel.viewState.value.currentSku)

        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()

        assertEquals(listOf("annual_30"), store.purchased)
        assertEquals(0, openedSubscriptions)
        assertTrue(viewModel.viewState.value.purchased)
    }

    @Test
    fun aScheduledChangeIsShownOnBothPlans() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30", renewsTo = "annual_05"))
        val viewModel = viewModel()
        advanceUntilIdle()
        val state = viewModel.viewState.value
        val billing = state.toStoreBilling(suggestedPrice = null) {}
        val supporter = state.catalog.supporterRungs.first { it.sku == "annual_05" }

        assertTrue(billing.schedules(supporter))
        assertFalse(billing.selectable(supporter))
        assertTrue(billing.keepsCurrent(state.catalog.cloudAnnual))
        assertTrue(billing.selectable(state.catalog.cloudAnnual))
        assertFalse(billing.owns(state.catalog.cloudAnnual))
    }

    @Test
    fun aFailedPurchaseKeepsStoreKitTextOutOfTheDialog() = runTest(dispatcher) {
        store.purchaseResult = AppStorePurchaseResult.Failed("SKErrorDomain error 0")
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()

        assertTrue(viewModel.viewState.value.failed)
        assertEquals("SKErrorDomain error 0", events.last()[AnalyticsEvents.PARAM_RESULT])
    }

    @Test
    fun thePlanIsReadFromTheAppStoreNotTheStoredCopy() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30"))
        purchases.refresh()
        store.entitlements = listOf(transaction("annual_30", willAutoRenew = false))

        val viewModel = viewModel()
        advanceUntilIdle()

        assertTrue(viewModel.viewState.value.currentCanceled)
        assertFalse(viewModel.viewState.value.loadingPlan)
    }

    @Test
    fun aPlanCanBeBoughtWhileThePlanLoads() = runTest(dispatcher) {
        val entitlements = CompletableDeferred<Unit>()
        store.entitlementsGate = entitlements
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()

        assertEquals(listOf("annual_30"), store.purchased)

        store.entitlements = listOf(transaction("annual_30"))
        entitlements.complete(Unit)
        advanceUntilIdle()

        assertTrue(viewModel.viewState.value.purchased)
    }

    @Test
    fun unreadableSavedPurchasesStillShowThePlan() = runTest(dispatcher) {
        readFails = true
        store.entitlements = listOf(transaction("annual_30"))
        val viewModel = viewModel()
        advanceUntilIdle()

        assertFalse(viewModel.viewState.value.loadingPlan)
        assertEquals("annual_30", viewModel.viewState.value.currentSku)
    }

    @Test
    fun thePlanIsShownAsSoonAsTheButtonsUnlock() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30"))
        val viewModel = viewModel()
        val states = mutableListOf<AppStoreCheckoutViewModel.ViewState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.viewState.collect { states.add(it) }
        }
        advanceUntilIdle()

        assertEquals("annual_30", viewModel.viewState.value.currentSku)
        assertTrue(states.filterNot { it.loadingPlan }.all { it.currentSku == "annual_30" })
    }

    @Test
    fun anUnreadablePlanStillLetsTheUserBuy() = runTest(dispatcher) {
        store.entitlementsError = AppStoreException("offline")
        val viewModel = viewModel()
        advanceUntilIdle()

        assertFalse(viewModel.viewState.value.loadingPlan)
        assertNull(viewModel.viewState.value.currentSku)
    }

    @Test
    fun aDowngradeIsScheduledForTheNextRenewal() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30"))
        val viewModel = viewModel()
        advanceUntilIdle()
        val supporter = viewModel.viewState.value.catalog.supporterRungs.first { it.sku == "annual_05" }
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_05"))
        store.entitlements = listOf(transaction("annual_30", renewsTo = "annual_05"))

        viewModel.select(supporter)
        advanceUntilIdle()

        val state = viewModel.viewState.value
        assertFalse(state.purchased)
        assertFalse(state.failed)
        assertEquals("annual_30", state.currentSku)
        assertEquals("annual_05", state.scheduledSku)
        assertTrue(state.toStoreBilling(suggestedPrice = null) {}.sellsCurrentSku)
        assertEquals(AnalyticsEvents.Checkout.SCHEDULED, events.last()[AnalyticsEvents.PARAM_RESULT])
    }

    @Test
    fun aDowngradeWithoutRenewalInfoIsStillScheduled() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30"))
        val viewModel = viewModel()
        advanceUntilIdle()
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_05"))

        viewModel.select(viewModel.viewState.value.catalog.supporterRungs.first { it.sku == "annual_05" })
        advanceUntilIdle()

        assertFalse(viewModel.viewState.value.purchased)
        assertEquals("annual_30", viewModel.viewState.value.currentSku)
    }

    @Test
    fun aPurchaseIsRecordedAfterThePaywallCloses() = runTest(dispatcher) {
        val entitlements = CompletableDeferred<Unit>()
        store.entitlementsGate = entitlements
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))
        store.entitlements = listOf(transaction("annual_30"))
        val purchase = launch { purchases.purchase("annual_30") }
        advanceUntilIdle()

        purchase.cancel()
        entitlements.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("annual_30"), subscribed)
    }

    @Test
    fun aPurchaseIsRecordedWhenThePaywallClosesDuringTheSheet() = runTest(dispatcher) {
        val sheet = CompletableDeferred<Unit>()
        store.purchaseGate = sheet
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))
        store.entitlements = listOf(transaction("annual_30"))
        val purchase = launch { purchases.purchase("annual_30") }
        advanceUntilIdle()

        purchase.cancel()
        sheet.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("annual_30"), subscribed)
    }

    @Test
    fun thePlanIsReadAgainOnReturningToTheApp() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30", renewsTo = "annual_05"))
        val viewModel = viewModel()
        advanceUntilIdle()
        store.entitlements = listOf(transaction("annual_30"))

        viewModel.refreshPlan()
        advanceUntilIdle()

        assertNull(viewModel.viewState.value.scheduledSku)
    }

    @Test
    fun aPlanChangedInTheAppStoreIsAnnouncedOnReturningToTheApp() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_05"))
        val viewModel = viewModel()
        advanceUntilIdle()
        store.entitlements = listOf(transaction("annual_30"))

        viewModel.refreshPlan()
        advanceUntilIdle()

        assertEquals(listOf("annual_30"), subscribed)
    }

    @Test
    fun aPlanChangedInTheAppStoreIsAnnouncedAfterThePaywallCloses() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_05"))
        val viewModel = viewModel()
        advanceUntilIdle()
        store.entitlements = listOf(transaction("annual_30"))
        val entitlements = CompletableDeferred<Unit>()
        store.entitlementsGate = entitlements

        viewModel.refreshPlan()
        advanceUntilIdle()
        viewModel.viewModelScope.cancel()
        entitlements.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("annual_30"), subscribed)
    }

    @Test
    fun aPurchaseIsPickedUpOnReturningWhenTheStoreCannotBeReread() = runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        store.entitlementsError = AppStoreException("offline")
        store.purchaseResult = AppStorePurchaseResult.Purchased(transaction("annual_30"))
        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()
        store.entitlementsError = null
        store.entitlements = listOf(transaction("annual_30"))

        viewModel.refreshPlan()
        advanceUntilIdle()

        assertEquals("annual_30", viewModel.viewState.value.currentSku)
        assertEquals(listOf("annual_30"), subscribed)
    }

    @Test
    fun aScheduledChangeIsUndoneInTheAppStore() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30", renewsTo = "annual_05"))
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()

        assertEquals(1, openedSubscriptions)
        assertTrue(store.purchased.isEmpty())
    }

    @Test
    fun aCancelledPurchaseIsNotAnError() = runTest(dispatcher) {
        store.purchaseResult = AppStorePurchaseResult.Cancelled
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()

        assertFalse(viewModel.viewState.value.failed)
        assertFalse(viewModel.viewState.value.purchased)
    }

    @Test
    fun aCancelledSubscriptionIsResumedInTheAppStore() = runTest(dispatcher) {
        store.entitlements = listOf(transaction("annual_30", willAutoRenew = false))
        purchases.refresh()
        val viewModel = viewModel()
        advanceUntilIdle()
        val store = viewModel.viewState.value.toStoreBilling(suggestedPrice = null) {}

        viewModel.select(viewModel.viewState.value.catalog.cloudAnnual!!)
        advanceUntilIdle()

        assertTrue(store.sellsCurrentSku)
        assertEquals(1, openedSubscriptions)
        assertTrue(this@AppStoreCheckoutViewModelTest.store.purchased.isEmpty())
    }

    @Test
    fun anUnreachableStoreLeavesThePricesUnavailable() = runTest(dispatcher) {
        store.productsError = AppStoreException("offline")
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.viewState.value
        assertFalse(state.loadingPrices)
        val billing = state.toStoreBilling(suggestedPrice = null) {}
        assertTrue(billing.unavailable(billing.catalog.cloudAnnual))
        assertEquals(1, store.productCalls)
    }

    private fun viewModel() = AppStoreCheckoutViewModel(
        client = store,
        purchases = purchases,
        reporting = reporting,
        openSubscriptions = { openedSubscriptions++ },
    )

    private fun transaction(
        productId: String,
        willAutoRenew: Boolean = true,
        renewsTo: String? = null,
        id: String = "1000",
        familyShared: Boolean = false,
    ) = AppStoreTransaction(
        productId = productId,
        originalTransactionId = id,
        expiresAt = 0,
        signedTransaction = "jws",
        willAutoRenew = willAutoRenew,
        familyShared = familyShared,
        renewsTo = renewsTo,
    )

    private class FakeStore : AppStoreClient {
        var purchaseResult: AppStorePurchaseResult = AppStorePurchaseResult.Cancelled
        var entitlements: List<AppStoreTransaction> = emptyList()
        var entitlementsGate: CompletableDeferred<Unit>? = null
        var purchaseGate: CompletableDeferred<Unit>? = null
        var entitlementsError: Exception? = null
        var productsError: Exception? = null
        var requested: List<String> = emptyList()
        var productCalls = 0
        val purchased = mutableListOf<String>()

        override suspend fun products(ids: List<String>): List<AppStoreProduct> {
            productCalls++
            requested = ids
            productsError?.let { throw it }
            return CATALOG.filter { it.id in ids }
        }

        override suspend fun purchase(productId: String): AppStorePurchaseResult {
            purchased.add(productId)
            purchaseGate?.await()
            return purchaseResult
        }

        override suspend fun currentEntitlements(): List<AppStoreTransaction> {
            entitlementsGate?.await()
            entitlementsError?.let { throw it }
            return entitlements
        }

        override suspend fun sync() = true

        override fun listen(onUpdate: () -> Unit) {}
    }

    companion object {
        private val CATALOG = listOf(
            AppStoreProduct("annual_30", "$29.99", 2999, "USD", trialDays = 7),
            AppStoreProduct("monthly_03", "$2.99", 299, "USD", trialDays = 7),
            AppStoreProduct("annual_05", "$4.99", 499, "USD"),
            AppStoreProduct("annual_10", "$9.99", 999, "USD"),
        )
    }
}
