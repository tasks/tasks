package org.tasks.compose.pricing

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.analytics.AnalyticsEvents
import org.tasks.billing.BillingCatalog
import org.tasks.billing.BillingOption

@OptIn(ExperimentalTestApi::class)
class CloudTierCardTest {

    private val annual = BillingOption(
        priceId = "pri_30",
        sku = "annual_30",
        amountCents = 2999,
        entitles = true,
    )

    private val monthly = BillingOption(
        priceId = "pri_03",
        sku = "monthly_03",
        amountCents = 299,
        interval = BillingOption.INTERVAL_MONTH,
        entitles = true,
    )

    private val supporter = BillingOption(
        priceId = "pri_05",
        sku = "annual_05",
        amountCents = 499,
    )

    @Test
    fun thePriceAlreadyBilledCannotBeBoughtAgain() = runComposeUiTest {
        showPaywall(
            StoreBilling(
                catalog = catalog(annual, monthly),
                currentSku = "annual_30",
                onSelect = {},
            )
        )

        onNodeWithText("Subscribed").assertIsNotEnabled()
        assertNotShowing("Subscribe for \$29.99/year")
    }

    @Test
    fun aSubscriptionThatStoppedBillingCanBeBoughtAgain() = runComposeUiTest {
        showPaywall(
            StoreBilling(
                catalog = catalog(annual, monthly),
                currentSku = "annual_30",
                sellsCurrentSku = true,
                onSelect = {},
            )
        )

        onNodeWithText("Subscribe for \$29.99/year").assertIsEnabled()
    }

    @Test
    fun aCloudSubscriberSeesTheirPlanMarkedInsteadOfARecommendation() = runComposeUiTest {
        showPaywall(
            StoreBilling(
                catalog = catalog(annual, monthly, supporter),
                currentSku = "monthly_03",
                onSelect = {},
            ),
            mode = PricingMode.CLOUD_FIRST,
        )

        onNodeWithText("CURRENT SUBSCRIPTION").assertExists()
        assertNotShowing("RECOMMENDED")
    }

    @Test
    fun aSupporterSeesTheirTierMarkedAndNoRecommendation() = runComposeUiTest {
        showPaywall(
            StoreBilling(
                catalog = catalog(annual, monthly, supporter),
                currentSku = "annual_05",
                onSelect = {},
            ),
            mode = PricingMode.CLOUD_FIRST,
        )

        onNodeWithText("CURRENT SUBSCRIPTION").assertExists()
        assertNotShowing("RECOMMENDED")
        onNodeWithText("Subscribed").assertIsNotEnabled()
    }

    @Test
    fun aSupporterOnARetiredTierIsStillMarkedAsCurrent() = runComposeUiTest {
        showPaywall(
            StoreBilling(
                catalog = catalog(annual, monthly, supporter),
                currentSku = "annual_07",
                onSelect = {},
            ),
            mode = PricingMode.CLOUD_FIRST,
        )

        onNodeWithText("CURRENT SUBSCRIPTION").assertExists()
        assertNotShowing("RECOMMENDED")
    }

    @Test
    fun aKnownSupporterIsMarkedBeforeTheStoreAnswers() = runComposeUiTest {
        showPaywall(
            StoreBilling(loadingPrices = true, onSelect = {}),
            mode = PricingMode.CLOUD_FIRST,
            subscribedSku = "annual_05",
        )

        onNodeWithText("CURRENT SUBSCRIPTION").assertExists()
        assertNotShowing("RECOMMENDED")
    }

    @Test
    fun aKnownCloudSubscriberIsMarkedBeforeTheStoreAnswers() = runComposeUiTest {
        showPaywall(
            StoreBilling(loadingPrices = true, onSelect = {}),
            mode = PricingMode.CLOUD_FIRST,
            subscribedSku = "annual_30",
        )

        onNodeWithText("CURRENT SUBSCRIPTION").assertExists()
        assertNotShowing("RECOMMENDED")
    }

    @Test
    fun aSubscriptionTheStoreCannotSeeIsStillMarked() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.CLOUD_FIRST,
            subscribedSku = "annual_30",
        )

        onNodeWithText("CURRENT SUBSCRIPTION").assertExists()
        assertNotShowing("RECOMMENDED")
    }

    @Test
    fun withoutASubscriptionCloudIsRecommended() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.CLOUD_FIRST,
        )

        onNodeWithText("RECOMMENDED").assertExists()
        assertNotShowing("CURRENT SUBSCRIPTION")
        assertNotShowing("Subscribed")
    }

    @Test
    fun aCardBilledAndroidSupporterTierUnlocksTheOtherPlatforms() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.forSource(AnalyticsEvents.SOURCE_SETTINGS, SupporterFeatures.ANDROID_CARD),
            supporterFeatures = SupporterFeatures.ANDROID_CARD,
        )

        assertShowing("Unlock Tasks.org for desktop and iOS")
        assertNotShowing("Unlock Tasks.org for Android")
        assertShowing("No more donation reminders")
        assertShowing("Support open source software")
        assertNotShowing("Custom themes and icons")
    }

    @Test
    fun fDroidUsersAreNotSteeredTowardsCloud() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.forSource(AnalyticsEvents.SOURCE_SETTINGS, SupporterFeatures.ANDROID_CARD),
            supporterFeatures = SupporterFeatures.ANDROID_CARD,
        )

        assertNotShowing("RECOMMENDED")
    }

    @Test
    fun fDroidLeadsWithTheSupporterTier() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.forSource(AnalyticsEvents.SOURCE_SETTINGS, SupporterFeatures.ANDROID_CARD),
            supporterFeatures = SupporterFeatures.ANDROID_CARD,
        )

        assertTrue(
            "expected the supporter card above the cloud card",
            top("Tasks.org Supporter") < top("Tasks.org Cloud"),
        )
    }

    @Test
    fun anFDroidCloudSubscriberStillSeesTheirPlanMarked() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), currentSku = "annual_30", onSelect = {}),
            mode = PricingMode.forSource(AnalyticsEvents.SOURCE_SETTINGS, SupporterFeatures.ANDROID_CARD),
            supporterFeatures = SupporterFeatures.ANDROID_CARD,
        )

        onNodeWithText("CURRENT SUBSCRIPTION").assertExists()
    }

    @Test
    fun aDesktopSupporterTierListsWhatTheDesktopPaywallLocks() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.CLOUD_FIRST,
            supporterFeatures = SupporterFeatures.DESKTOP,
        )

        assertShowing("Unlock Tasks.org for Android, iOS, and desktop")
        assertShowing("Custom themes and icons")
        assertShowing("Sync with Google Tasks, CalDAV, and EteSync")
        assertShowing("Support open source software")
        assertNotShowing("No more donation reminders")
    }

    @Test
    fun aPlayBilledSupporterTierUnlocksEveryPlatform() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.CLOUD_FIRST,
        )

        assertShowing("Unlock Tasks.org for Android, iOS, and desktop")
        assertShowing("Custom themes and icons")
        assertShowing("Self-hosted synchronization with CalDAV and EteSync")
        assertShowing("Support open source software")
    }

    @Test
    fun aSignedInSubscribersButtonLinesUpWithTheSupporterCardsButton() = runComposeUiTest {
        showPaywall(
            StoreBilling(
                catalog = catalog(annual, monthly, supporter),
                currentSku = "annual_30",
                onSelect = {},
            ),
            mode = PricingMode.CLOUD_FIRST,
            showSignIn = false,
            width = 1000.dp,
        )

        assertEquals(
            onNodeWithText("Change to \$4.99/year").getBoundsInRoot().bottom,
            onNodeWithText("Subscribed").getBoundsInRoot().bottom,
        )
    }

    @Test
    fun aPaywallOpenedByAFeatureLeadsWithTheSupporterTier() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.SUPPORTER_FIRST,
        )

        assertTrue(
            "expected the supporter card above the cloud card",
            top("Tasks.org Supporter") < top("Tasks.org Cloud"),
        )
        assertNotShowing("RECOMMENDED")
    }

    @Test
    fun onAWideScreenTheSupporterTierLeadsFromTheLeft() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual, monthly, supporter), onSelect = {}),
            mode = PricingMode.SUPPORTER_FIRST,
            width = 1000.dp,
        )

        assertTrue(
            "expected the supporter card left of the cloud card",
            onNodeWithText("Tasks.org Supporter").getBoundsInRoot().left <
                    onNodeWithText("Tasks.org Cloud").getBoundsInRoot().left,
        )
    }

    private fun ComposeUiTest.top(text: String): Float =
        onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    @Test
    fun anUncertainMonthlyBreakdownIsNotShown() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual.copy(formatted = "${'$'}29.99"), monthly, supporter.copy(formatted = "${'$'}4.99")), onSelect = {}),
            mode = PricingMode.CLOUD_FIRST,
        )

        assertNotShowing("billed annually")
    }

    @Test
    fun aMissingMonthlyBreakdownKeepsTheCardTheSameHeight() = runComposeUiTest {
        showPaywall(
            StoreBilling(catalog = catalog(annual.copy(formatted = "${'$'}29.99"), monthly), onSelect = {}),
            mode = PricingMode.CLOUD_FIRST,
        )
        val annualTop = top(CLOUD_DESCRIPTION)

        onNodeWithText("Monthly").performClick()
        waitForIdle()

        assertEquals(annualTop, top(CLOUD_DESCRIPTION))
    }

    private fun catalog(vararg prices: BillingOption) = BillingCatalog.from(prices.toList())

    private companion object {
        const val CLOUD_DESCRIPTION = "Unlock all in-app features and connect to Tasks.org Cloud sync."
    }
}
