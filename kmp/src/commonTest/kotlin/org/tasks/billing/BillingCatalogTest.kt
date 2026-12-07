package org.tasks.billing

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val US = "en-US"

class BillingCatalogTest {
    private fun price(
        sku: String,
        cents: Int,
        interval: String = BillingOption.INTERVAL_YEAR,
        entitles: Boolean = false,
        trialDays: Int = 0,
        currency: String = "USD",
        formatted: String? = null,
    ) = BillingOption(
        priceId = "pri_$sku",
        sku = sku,
        amountCents = cents,
        currency = currency,
        interval = interval,
        entitles = entitles,
        trialDays = trialDays,
        formatted = formatted,
    )

    @Test
    fun aStoreFormattedPriceIsPreferredOverOurOwn() {
        val option = price("annual_30", 2799, currency = "EUR", formatted = "\u20AC27,99")

        assertEquals("\u20AC27,99", option.formattedPrice)
    }

    @Test
    fun withoutAStoreFormattedPriceTheAmountIsFormatted() {
        assertEquals(formatAmount(2999, "USD"), price("annual_30", 2999).formattedPrice)
    }

    @Test
    fun aMonthlyOptionReportsItsStoreFormattedPriceAsThePerMonthFigure() {
        val option = price(
            "monthly_03",
            299,
            interval = BillingOption.INTERVAL_MONTH,
            currency = "EUR",
            formatted = "\u20AC2,99",
        )

        assertEquals("\u20AC2,99", option.formattedMonthlyPrice)
    }

    private fun ladder() = BillingCatalog(
        support = (1..10).map { dollars ->
            price("annual_" + dollars.toString().padStart(2, '0'), dollars * 100 - 1)
        },
    )

    @Test
    fun showsAnAnnualPriceAsAPerMonthFigure() {
        val annual = BillingCatalog.from(listOf(price("annual_30", 2999, entitles = true)))

        assertEquals(formatAmount(250, "USD"), annual.cloudAnnual?.formattedMonthlyPrice)
        assertEquals(formatAmount(2999, "USD"), annual.cloudAnnual?.formattedPrice)
    }

    @Test
    fun aMonthlyPriceIsAlreadyPerMonth() {
        val monthly = BillingCatalog.from(
            listOf(price("monthly_03", 299, BillingOption.INTERVAL_MONTH, entitles = true))
        )

        assertEquals(formatAmount(299, "USD"), monthly.cloudMonthly?.formattedMonthlyPrice)
    }

    @Test
    fun theSliderStopsAtWhatStripeSells() {
        val catalog = BillingCatalog.from(listOf(price("annual_03", 299), price("annual_04", 399)))

        assertEquals(listOf("annual_03", "annual_04"), catalog.supporterRungs.map { it.sku })
    }

    @Test
    fun aMonthlyPriceAddsNoPositionOfItsOwn() {
        val catalog = BillingCatalog.from(
            listOf(
                price("annual_12", 1199),
                price("monthly_01", 99, BillingOption.INTERVAL_MONTH),
            )
        )

        assertEquals(listOf("annual_12"), catalog.supporterRungs.map { it.sku })
    }

    @Test
    fun aTierBeyondTheUsualLadderStillGetsARung() {
        val catalog = BillingCatalog.from(listOf(price("annual_03", 299), price("annual_40", 3999)))

        assertEquals(listOf(299, 3999), catalog.supporterRungs.map { it.amountCents })
    }

    @Test
    fun ordersTheRungsCheapestFirst() {
        val catalog = BillingCatalog(
            support = listOf(price("annual_12", 1199), price("annual_03", 299)),
        )

        assertEquals(listOf(299, 1199), catalog.supporterRungs.map { it.amountCents })
    }

    @Test
    fun noSupporterTierMeansNoSliderAtAll() {
        val catalog = BillingCatalog.from(listOf(price("annual_30", 2999, entitles = true)))

        assertTrue(catalog.supporterRungs.isEmpty())
    }

    @Test
    fun carriesTheTrialTheServerNames() {
        val catalog = BillingCatalog.from(
            listOf(
                price("annual_30", 3000, entitles = true, trialDays = 7),
                price("annual_01", 100),
            )
        )

        assertEquals(7, catalog.cloudAnnual?.trialDays)
        assertEquals(0, catalog.support.single().trialDays)
    }

    @Test
    fun keepsMonthlyAheadOfAnnualWithinATier() {
        val catalog = BillingCatalog.from(
            listOf(
                price("annual_12", 1200),
                price("monthly_03", 300, BillingOption.INTERVAL_MONTH),
                price("annual_01", 100),
                price("monthly_01", 100, BillingOption.INTERVAL_MONTH),
            )
        )

        assertEquals(
            listOf("monthly_01", "monthly_03", "annual_01", "annual_12"),
            catalog.support.map { it.sku },
        )
    }

    @Test
    fun splitsTheLadderOnWhatTheServerSaysItUnlocks() {
        val catalog = BillingCatalog.from(
            listOf(
                price("monthly_01", 100, BillingOption.INTERVAL_MONTH),
                price("monthly_03", 300, BillingOption.INTERVAL_MONTH, entitles = true),
                price("annual_01", 100),
                price("annual_30", 3000, entitles = true),
            )
        )

        assertEquals(listOf("monthly_03", "annual_30"), catalog.cloud.map { it.sku })
        assertEquals(listOf("monthly_01", "annual_01"), catalog.support.map { it.sku })
    }

    @Test
    fun neverInfersEntitlementFromTheAmount() {
        val catalog = BillingCatalog.from(listOf(price("annual_30", 3000, entitles = false)))

        assertTrue(catalog.cloud.isEmpty())
        assertEquals(listOf("annual_30"), catalog.support.map { it.sku })
        assertNull(catalog.cloudAnnual)
    }

    @Test
    fun ordersEachListCheapestFirst() {
        val catalog = BillingCatalog.from(
            listOf(
                price("annual_25", 2500),
                price("annual_01", 100),
                price("annual_12", 1200),
            )
        )

        assertEquals(listOf(100, 1200, 2500), catalog.support.map { it.amountCents })
    }

    @Test
    fun picksOneCloudRungPerBillingPeriod() {
        val catalog = BillingCatalog.from(
            listOf(
                price("monthly_03", 300, BillingOption.INTERVAL_MONTH, entitles = true),
                price("annual_30", 3000, entitles = true),
            )
        )

        assertEquals("monthly_03", catalog.cloudMonthly?.sku)
        assertEquals("annual_30", catalog.cloudAnnual?.sku)
    }

    @Test
    fun formatsThePriceFromTheCatalog() {
        val catalog = BillingCatalog.from(
            listOf(
                price("monthly_03", 300, BillingOption.INTERVAL_MONTH, entitles = true),
                price("annual_30", 3000, entitles = true),
                price("annual_01", 100),
            )
        )

        assertEquals(formatAmount(300, "USD"), catalog.cloudMonthly?.formattedPrice)
        assertEquals(formatAmount(3000, "USD"), catalog.cloudAnnual?.formattedPrice)
        assertEquals(formatAmount(100, "USD"), catalog.support.first().formattedPrice)
    }

    @Test
    fun dollarsGetTheDollarSign() {
        assertEquals("$2.99", formatAmount(299, "USD", US))
    }

    @Test
    fun eurosGetTheEuroSign() {
        assertEquals("\u20AC3.00", formatAmount(300, "EUR", US))
        assertEquals("\u20AC0.99", formatAmount(99, "EUR", US))
    }

    @Test
    fun theUsersLocalePlacesTheSymbol() {
        assertEquals("3,00\u00A0\u20AC", formatAmount(300, "EUR", "de-DE"))
    }

    @Test
    fun yenGetsTheYenSignAndNoMinorUnit() {
        assertEquals("\u00A51,740", formatAmount(1740, "JPY", US))
    }

    @Test
    fun aStripeZeroDecimalCurrencyShowsNoMinorUnit() {
        val formatted = formatAmount(5000, "MGA", US)

        assertTrue(formatted.contains("5,000"), formatted)
        assertFalse(formatted.contains("."), formatted)
    }

    @Test
    fun currencyCaseDoesNotMatter() {
        assertEquals("\u00A51,740", formatAmount(1740, "jpy", US))
        assertEquals("$2.99", formatAmount(299, "usd", US))
    }

    @Test
    fun stripeSendsUgandanShillingsWithTwoDecimals() {
        val formatted = formatAmount(5_000_000, "UGX", US)

        assertTrue(formatted.contains("50,000"), formatted)
        assertFalse(formatted.contains("."), formatted)
    }

    @Test
    fun stripeSendsIcelandicKronurWithTwoDecimals() {
        val formatted = formatAmount(50_000, "ISK", US)

        assertTrue(formatted.contains("500"), formatted)
        assertFalse(formatted.contains("."), formatted)
    }

    @Test
    fun aMonthlyShareOfKronurRoundsToWholeKronur() {
        val formatted = formatAmount(4167, "ISK", US)

        assertTrue(formatted.endsWith("42"), formatted)
        assertFalse(formatted.contains("."), formatted)
    }

    @Test
    fun aKronurFractionRoundsUpRatherThanUnderquoting() {
        val formatted = formatAmount(4201, "ISK", US)

        assertTrue(formatted.endsWith("43"), formatted)
    }

    @Test
    fun aCreditRoundsDownRatherThanOverstatingIt() {
        val formatted = formatAmount(4201, "ISK", US, roundUp = false)

        assertTrue(formatted.endsWith("42"), formatted)
    }

    @Test
    fun aCreditIsNeverShownAsMoreThanIsHeld() {
        val formatted = formatCredit(4201, "ISK")!!

        assertTrue(formatted.contains("42"), formatted)
        assertFalse(formatted.contains("43"), formatted)
    }

    @Test
    fun aCreditThatRoundsDownToNothingIsHidden() {
        assertNull(formatCredit(50, "ISK"))
    }

    @Test
    fun aMonthlyShareRoundsUpToTheNextMinorUnit() {
        val annual = price("annual_30", 3001)

        assertEquals(formatAmount(251, "USD"), annual.formattedMonthlyPrice)
    }

    @Test
    fun anUnknownCurrencyIsNamed() {
        assertEquals("1.00 XYZ", formatAmount(100, "xyz", US))
    }

    @Test
    fun aNegativeAmountWithAnUnknownCurrencyKeepsItsSign() {
        assertEquals("-0.50 XYZ", formatAmount(-50, "XYZ", US))
    }

    @Test
    fun yenSubscribeLabelMatchesTheCharge() {
        val price = price("annual_12", 1740, currency = "JPY")

        assertEquals(formatAmount(1740, "JPY"), price.formattedPrice)
        assertEquals(formatAmount(145, "JPY"), price.formattedMonthlyPrice)
    }

    @Test
    fun aStoreFormattedPriceWithoutAMonthlyShareIsNotCalculated() {
        val option = price("annual_30", 3000, formatted = "${'$'}30.00")

        assertNull(option.formattedMonthlyPrice)
    }

    @Test
    fun aMonthlyPlanShowsItsStoreFormattedPrice() {
        val option = price("monthly_03", 300, BillingOption.INTERVAL_MONTH, formatted = "${'$'}3.00")

        assertEquals("${'$'}3.00", option.formattedMonthlyPrice)
    }

    @Test
    fun findsAnOfferBySku() {
        val catalog = BillingCatalog.from(
            listOf(
                price("annual_30", 3000, entitles = true),
                price("annual_01", 100),
            )
        )

        assertEquals(3000, catalog.price("annual_30")?.amountCents)
        assertEquals(100, catalog.price("annual_01")?.amountCents)
        assertNull(catalog.price("annual_99"))
        assertNull(catalog.price(null))
    }

    @Test
    fun anEmptyLadderSellsNothing() {
        assertTrue(BillingCatalog.from(emptyList()).isEmpty)
    }

    @Test
    fun readsTheRungTheSliderLandsOn() {
        val catalog = ladder()

        assertEquals("annual_01", catalog.supporterRungAt(0f)?.sku)
        assertEquals("annual_03", catalog.supporterRungAt(2f)?.sku)
        assertEquals("annual_10", catalog.supporterRungAt(9f)?.sku)
    }

    @Test
    fun aTickThatLandsJustShortStillReadsItsOwnRung() {
        val catalog = ladder()

        assertEquals("annual_03", catalog.supporterRungAt(1.9999999f)?.sku)
        assertEquals("annual_02", catalog.supporterRungAt(0.9999999f)?.sku)
        assertEquals("annual_04", catalog.supporterRungAt(3.0000002f)?.sku)
    }

    @Test
    fun theSliderStaysInsideTheLadder() {
        val catalog = ladder()

        assertEquals("annual_01", catalog.supporterRungAt(-1f)?.sku)
        assertEquals("annual_10", catalog.supporterRungAt(99f)?.sku)
    }

    @Test
    fun aSingleRungIsTheOnlyPlaceTheSliderCanLand() {
        val catalog = BillingCatalog(support = listOf(price("annual_01", 99)))

        assertEquals("annual_01", catalog.supporterRungAt(1f)?.sku)
    }

    @Test
    fun anEmptyLadderHasNoRungToLandOn() {
        assertNull(BillingCatalog().supporterRungAt(0f))
    }

    @Test
    fun opensOnTheRungMatchingTheSuggestedPrice() {
        val catalog = ladder()

        assertEquals(0, catalog.supporterRungFor(dollars = 1))
        assertEquals(2, catalog.supporterRungFor(dollars = 3))
        assertEquals(9, catalog.supporterRungFor(dollars = 10))
    }

    @Test
    fun aRungPricedAPennyUnderTheDollarIsStillThatDollar() {
        val catalog = ladder()

        assertEquals(299, catalog.supporterRungAt(catalog.supporterRungFor(3).toFloat())?.amountCents)
        assertEquals(999, catalog.supporterRungAt(catalog.supporterRungFor(10).toFloat())?.amountCents)
    }

    @Test
    fun aSuggestionAboveTheLadderOpensOnItsTopRung() {
        assertEquals(9, ladder().supporterRungFor(dollars = 50))
    }

    @Test
    fun anEmptyLadderHasNoRungToOpenOn() {
        assertEquals(-1, BillingCatalog().supporterRungFor(dollars = 10))
    }

    @Test
    fun noSuggestionOpensOnTheDefaultRung() {
        val catalog = ladder()

        assertEquals(
            catalog.supporterRungFor(dollars = DEFAULT_NAME_YOUR_PRICE),
            catalog.supporterRungFor(dollars = null),
        )
    }

    @Test
    fun theRungIsPickedByItsTierNotItsLocalPrice() {
        val catalog = BillingCatalog(
            support = (1..10).map { dollars ->
                price(
                    sku = "annual_" + dollars.toString().padStart(2, '0'),
                    cents = dollars * 8300,
                    currency = "INR",
                )
            },
        )

        assertEquals(9, catalog.supporterRungFor(dollars = null))
        assertEquals("annual_10", catalog.supporterRungAt(9f)?.sku)
        assertEquals("annual_05", catalog.supporterRungAt(catalog.supporterRungFor(5).toFloat())?.sku)
    }

    @Test
    fun aTierTheStoreDoesNotSellOpensOnTheNextOneUp() {
        val catalog = BillingCatalog(
            support = listOf(price("annual_03", 299), price("annual_10", 999)),
        )

        assertEquals(1, catalog.supporterRungFor(dollars = 5))
    }

    @Test
    fun pairsEachRungWithTheMonthlyPriceOfTheSameTier() {
        val catalog = BillingCatalog.from(
            listOf(
                price("annual_03", 299),
                price("monthly_03", 299, BillingOption.INTERVAL_MONTH),
                price("annual_05", 499),
            )
        )
        val rungs = catalog.supporterRungs

        assertEquals("monthly_03", catalog.supporterMonthlyFor(rungs[0])?.sku)
        assertNull(catalog.supporterMonthlyFor(rungs[1]))
    }

    @Test
    fun theTiersArePairedEvenWhenTheStorePricesThemDifferently() {
        val catalog = BillingCatalog.from(
            listOf(
                price("annual_03", 2988, currency = "INR"),
                price("monthly_03", 299, BillingOption.INTERVAL_MONTH, currency = "INR"),
            )
        )

        assertEquals(
            "monthly_03",
            catalog.supporterMonthlyFor(catalog.supporterRungs[0])?.sku,
        )
    }
}
