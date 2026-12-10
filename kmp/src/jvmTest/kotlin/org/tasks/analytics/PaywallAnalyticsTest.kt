package org.tasks.analytics

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.InMemoryDataStore
import org.tasks.billing.BillingProvider
import org.tasks.compose.pricing.PricingMode
import org.tasks.preferences.TasksPreferences

class PaywallAnalyticsTest {
    private class RecordingAnalytics : Analytics {
        override val tasksPreferences = TasksPreferences(InMemoryDataStore())
        override val analyticsEnabled = true
        val events = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun logEvent(event: String, vararg params: Pair<String, Any>) {
            events.add(event to params.toMap())
        }

        override fun addTask(source: String) = Unit
        override fun completeTask(source: String) = Unit
        override fun setSku(sku: String?) = Unit
    }

    private val analytics = RecordingAnalytics()

    private val paywall = PaywallAnalytics(
        analytics = analytics,
        source = AnalyticsEvents.SOURCE_SETTINGS,
        mode = PricingMode.SUPPORTER_FIRST,
        provider = BillingProvider.GOOGLE_PLAY,
    )

    private val dialog = mapOf(
        AnalyticsEvents.PARAM_SOURCE to AnalyticsEvents.SOURCE_SETTINGS,
        AnalyticsEvents.PARAM_TYPE to "SUPPORTER_FIRST",
        AnalyticsEvents.PARAM_PROVIDER to "google_play",
    )

    @Test
    fun nameYourPriceSelectedCarriesDialogAndDefaultPrice() {
        paywall.nameYourPriceSelected(AnalyticsEvents.SELECTION_PRESET, price = 12, defaultPrice = 6)

        assertEquals(
            AnalyticsEvents.PRICING_NYP_SELECT to dialog + mapOf(
                AnalyticsEvents.PARAM_SELECTION to AnalyticsEvents.SELECTION_PRESET,
                AnalyticsEvents.PARAM_PRICE to 12,
                AnalyticsEvents.PARAM_DEFAULT_PRICE to 6,
            ),
            analytics.events.single(),
        )
    }

    @Test
    fun customSelectionOmitsPrice() {
        paywall.nameYourPriceSelected(AnalyticsEvents.SELECTION_CUSTOM, price = null, defaultPrice = 6)

        assertEquals(
            AnalyticsEvents.PRICING_NYP_SELECT to dialog + mapOf(
                AnalyticsEvents.PARAM_SELECTION to AnalyticsEvents.SELECTION_CUSTOM,
                AnalyticsEvents.PARAM_DEFAULT_PRICE to 6,
            ),
            analytics.events.single(),
        )
    }

    @Test
    fun billingToggledCarriesDialog() {
        paywall.billingToggled(isAnnual = false)

        assertEquals(
            AnalyticsEvents.PRICING_BILLING_TOGGLE to dialog + mapOf(
                AnalyticsEvents.PARAM_PERIOD to AnalyticsEvents.PERIOD_MONTHLY,
            ),
            analytics.events.single(),
        )
    }

    @Test
    fun subscribeClickedCarriesDialog() {
        paywall.subscribeClicked(cloud = true)

        assertEquals(
            AnalyticsEvents.PRICING_SUBSCRIBE_CLICK to dialog + mapOf(
                AnalyticsEvents.PARAM_TIER to AnalyticsEvents.TIER_CLOUD,
            ),
            analytics.events.single(),
        )
    }

    @Test
    fun nameYourPriceSubscribeCarriesPriceAndDefaultPrice() {
        paywall.subscribeClicked(cloud = false, price = 6, defaultPrice = 6)

        assertEquals(
            AnalyticsEvents.PRICING_SUBSCRIBE_CLICK to dialog + mapOf(
                AnalyticsEvents.PARAM_TIER to AnalyticsEvents.TIER_NYP,
                AnalyticsEvents.PARAM_PRICE to 6,
                AnalyticsEvents.PARAM_DEFAULT_PRICE to 6,
            ),
            analytics.events.single(),
        )
    }

    @Test
    fun monthlySubscribeIsDistinguishableFromAnnualAtTheSameRung() {
        paywall.subscribeClicked(cloud = false, price = 1, monthly = true, defaultPrice = 12)
        paywall.subscribeClicked(cloud = false, price = 1, monthly = false, defaultPrice = 12)

        assertEquals(
            listOf(AnalyticsEvents.PERIOD_MONTHLY, AnalyticsEvents.PERIOD_ANNUAL),
            analytics.events.map { it.second[AnalyticsEvents.PARAM_PERIOD] },
        )
    }
}
