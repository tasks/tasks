package org.tasks.compose.pricing

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.billing.BillingCatalog
import org.tasks.billing.BillingOption

@OptIn(ExperimentalTestApi::class)
class NameYourPricePickerTest {

    private val rungs = listOf(
        BillingOption(priceId = "pri_01", sku = "annual_01", amountCents = 99),
        BillingOption(priceId = "pri_03", sku = "annual_03", amountCents = 299),
        BillingOption(priceId = "pri_05", sku = "annual_05", amountCents = 499),
    )

    private val monthly = BillingOption(
        priceId = "pri_05m",
        sku = "monthly_05",
        amountCents = 499,
        interval = BillingOption.INTERVAL_MONTH,
    )

    @Test
    fun theCardIsTheSameHeightOnEveryRung() = runComposeUiTest {
        showPaywall(
            store = StoreBilling(
                catalog = BillingCatalog.from(rungs + monthly),
                suggestedPrice = 1,
                onSelect = {},
            ),
            mode = PricingMode.SUPPORTER_FIRST,
        )

        assertShowing("Subscribe for \$0.99/year")
        val annualOnly = cardBottom()

        slideTo(1f)

        assertShowing("Subscribe for \$2.99/year")
        assertEquals(annualOnly, cardBottom(), 0f)

        slideTo(2f)

        assertShowing("\$4.99/year")
        assertShowing("\$4.99/month")
        assertEquals(annualOnly, cardBottom(), 0f)
    }

    @Test
    fun aSupporterIsNotOfferedTheirOwnPriceWhileTheStoreLooksItUp() = runComposeUiTest {
        showPaywall(
            store = StoreBilling(
                catalog = BillingCatalog.from(rungs),
                suggestedPrice = 3,
                loadingPlan = true,
                onSelect = {},
            ),
            mode = PricingMode.SUPPORTER_FIRST,
            subscribedSku = "annual_03",
        )

        onNodeWithText("Subscribed").assertIsNotEnabled()
    }

    private val ladder = listOf(1, 2, 6, 10, 12, 18).map { dollars ->
        BillingOption(
            priceId = "pri_$dollars",
            sku = "annual_" + dollars.toString().padStart(2, '0'),
            amountCents = dollars * 100 - 1,
        )
    }

    private fun ComposeUiTest.showLadder(suggestedPrice: Int? = null) = showPaywall(
        store = StoreBilling(
            catalog = BillingCatalog.from(ladder),
            suggestedPrice = suggestedPrice,
            onSelect = {},
        ),
        mode = PricingMode.SUPPORTER_FIRST,
    )

    @Test
    fun thePresetsOpenOnTheDefaultTier() = runComposeUiTest {
        showLadder()

        chip("\$11.99").assertIsSelected()
        assertShowing("Subscribe for \$11.99/year")
        assertTrue("expected the presets instead of a slider", sliders().isEmpty())
    }

    @Test
    fun aPresetPicksItsTier() = runComposeUiTest {
        showLadder()

        chip("\$5.99").performClick()

        assertShowing("Subscribe for \$5.99/year")
    }

    @Test
    fun customSwapsThePresetsForTheSlider() = runComposeUiTest {
        showLadder()

        onNodeWithText("Custom").performClick()

        assertTrue("expected the slider", sliders().isNotEmpty())
        assertTrue(
            "expected the presets to make way for the slider",
            onAllNodes(hasText("\$5.99")).fetchSemanticsNodes().isEmpty(),
        )
        assertShowing("Subscribe for \$11.99/year")
    }

    @Test
    fun aTierWithoutAPresetOpensOnTheSlider() = runComposeUiTest {
        showLadder(suggestedPrice = 2)

        assertTrue("expected the slider", sliders().isNotEmpty())
        assertShowing("Subscribe for \$1.99/year")
    }

    @Test
    fun anAboveAveragePriceOnTheSliderGetsFlair() = runComposeUiTest {
        showLadder(suggestedPrice = 10)

        assertTrue("expected the slider", sliders().isNotEmpty())
        assertShowing("Above average")
    }

    @Test
    fun aPriceBelowTheCutoffGetsNoFlair() = runComposeUiTest {
        showLadder(suggestedPrice = 6)
        onNodeWithText("Custom").performClick()
        slideTo(1f)

        assertShowing("Subscribe for \$1.99/year")
        assertNotShowing("Above average")
    }

    @Test
    fun sevenDollarsIsAboveAverage() = runComposeUiTest {
        showPaywall(
            store = StoreBilling(
                catalog = BillingCatalog.from(
                    listOf(6, 7).map { dollars ->
                        BillingOption(priceId = "pri_$dollars", sku = "annual_0$dollars", amountCents = dollars * 100 - 1)
                    }
                ),
                suggestedPrice = 7,
                onSelect = {},
            ),
            mode = PricingMode.SUPPORTER_FIRST,
        )

        assertShowing("Above average")
        slideTo(0f)
        assertNotShowing("Above average")
    }

    @Test
    fun thePresetsHaveNoFlair() = runComposeUiTest {
        showLadder()

        chip("\$17.99").performClick()

        assertNotShowing("Above average")
    }

    @Test
    fun aDollarAMonthIsAboveAverage() = runComposeUiTest {
        showPaywall(
            store = StoreBilling(
                catalog = BillingCatalog.from(
                    listOf(
                        BillingOption(priceId = "pri_01", sku = "annual_01", amountCents = 99),
                        BillingOption(
                            priceId = "pri_01m",
                            sku = "monthly_01",
                            amountCents = 99,
                            interval = BillingOption.INTERVAL_MONTH,
                        ),
                    )
                ),
                suggestedPrice = 1,
                onSelect = {},
            ),
            mode = PricingMode.SUPPORTER_FIRST,
        )

        assertTrue("expected the slider", sliders().isNotEmpty())
        assertEquals(1, onAllNodes(hasText("Above average")).fetchSemanticsNodes().size)
    }

    private val cloud = BillingOption(
        priceId = "pri_30",
        sku = "annual_30",
        amountCents = 2999,
        entitles = true,
    )

    private fun ComposeUiTest.showSupporter(currentSku: String?, suggestedPrice: Int?) = showPaywall(
        store = StoreBilling(
            catalog = BillingCatalog.from(ladder + cloud),
            currentSku = currentSku,
            suggestedPrice = suggestedPrice,
            onSelect = {},
        ),
        mode = PricingMode.CLOUD_FIRST,
    )

    @Test
    fun aSupporterPayingMoreIsUpgrading() = runComposeUiTest {
        showSupporter(currentSku = "annual_02", suggestedPrice = 2)

        onNodeWithText("Custom").assertDoesNotExist()
        slideTo(4f)

        assertShowing("Upgrade to \$11.99/year")
    }

    @Test
    fun aSupporterPayingLessIsChanging() = runComposeUiTest {
        showSupporter(currentSku = "annual_12", suggestedPrice = 12)

        chip("\$5.99").performScrollTo().performClick()

        assertShowing("Change to \$5.99/year")
    }

    @Test
    fun aSupporterMovingToCloudIsUpgrading() = runComposeUiTest {
        showSupporter(currentSku = "annual_06", suggestedPrice = 6)

        assertShowing("Upgrade to \$29.99/year")
    }

    @Test
    fun aNewCustomerIsSubscribing() = runComposeUiTest {
        showSupporter(currentSku = null, suggestedPrice = null)

        assertShowing("Subscribe for \$11.99/year")
        assertShowing("Subscribe for \$29.99/year")
    }

    @Test
    fun theHeaderOpensOnTheDefaultTier() = runComposeUiTest {
        showLadder()

        assertEquals(2, onAllNodes(hasText("\$11.99")).fetchSemanticsNodes().size)
        assertShowing("\$1.00/month, billed annually")
    }

    @Test
    fun choosingATierShowsItsPrice() = runComposeUiTest {
        showLadder()

        chip("\$5.99").performClick()

        assertEquals(2, onAllNodes(hasText("\$5.99")).fetchSemanticsNodes().size)
    }

    @Test
    fun choosingATierShowsItsMonthlyCost() = runComposeUiTest {
        showLadder()

        chip("\$17.99").performClick()

        assertShowing("\$1.50/month, billed annually")
    }

    @Test
    fun aMonthlySupporterIsBilledMonthly() = runComposeUiTest {
        showPaywall(
            store = StoreBilling(
                catalog = BillingCatalog.from(
                    listOf(
                        BillingOption(priceId = "pri_02", sku = "annual_02", amountCents = 199),
                        BillingOption(
                            priceId = "pri_02m",
                            sku = "monthly_02",
                            amountCents = 199,
                            interval = BillingOption.INTERVAL_MONTH,
                        ),
                    )
                ),
                currentSku = "monthly_02",
                suggestedPrice = 2,
                onSelect = {},
            ),
            mode = PricingMode.SUPPORTER_FIRST,
        )

        assertShowing("Billed monthly")
    }

    @Test
    fun aSupporterSeesWhatTheyPay() = runComposeUiTest {
        showSupporter(currentSku = "annual_02", suggestedPrice = 2)

        assertShowing("\$1.99")
    }

    private fun ComposeUiTest.chip(price: String) = onNode(hasText(price) and hasClickAction())

    private fun ComposeUiTest.sliders() =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)).fetchSemanticsNodes()

    private fun ComposeUiTest.slideTo(position: Float) {
        onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(position) }
        waitForIdle()
    }

    private fun ComposeUiTest.cardBottom() =
        onAllNodes(hasClickAction()).fetchSemanticsNodes().maxOf { it.positionInRoot.y + it.size.height }
}
