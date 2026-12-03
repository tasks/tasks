package org.tasks.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PlayCatalogTest {
    @Test
    fun microsBecomeCents() {
        assertEquals(3000, product("annual_30", priceAmountMicros = 30_000_000).option(Locale.US).amountCents)
    }

    @Test
    fun aMatchingPriceShowsTheMonthlyShareInTheSameFormat() {
        val price = product("annual_30", formattedPrice = "$29.99", priceAmountMicros = 29_990_000)
            .option(Locale.US)

        assertEquals("$29.99", price.formattedPrice)
        assertEquals("$2.50", price.formattedMonthlyPrice)
    }

    @Test
    fun yenMonthlyShareHasNoDecimals() {
        val price = product("annual_12", formattedPrice = "¥1,740", priceAmountMicros = 1_740_000_000, priceCurrencyCode = "JPY")
            .option(Locale.US)

        assertEquals("¥145", price.formattedMonthlyPrice)
    }

    @Test
    fun theMonthlyShareFollowsTheLocale() {
        val price = product("annual_30", formattedPrice = "27,99\u00A0€", priceAmountMicros = 27_990_000, priceCurrencyCode = "EUR")
            .option(Locale.GERMANY)

        assertEquals("2,34\u00A0€", price.formattedMonthlyPrice)
    }

    @Test
    fun aMismatchedPriceHidesTheMonthlyShare() {
        val price = product("annual_30", formattedPrice = "$29.99", priceAmountMicros = 29_990_000)
            .option(Locale.GERMANY)

        assertEquals("$29.99", price.formattedPrice)
        assertNull(price.formattedMonthlyPrice)
    }

    @Test
    fun anUnknownCurrencyHidesTheMonthlyShare() {
        val price = product("annual_30", formattedPrice = "30 XYZ", priceAmountMicros = 30_000_000, priceCurrencyCode = "XYZ")
            .option(Locale.US)

        assertEquals("30 XYZ", price.formattedPrice)
        assertNull(price.formattedMonthlyPrice)
    }

    @Test
    fun monthlyProductsHaveNoMonthlyShare() {
        val price = product("monthly_03", formattedPrice = "$2.99", priceAmountMicros = 2_990_000).option(Locale.US)

        assertNull(price.formattedMonthly)
        assertEquals("$2.99", price.formattedMonthlyPrice)
    }

    @Test
    fun aMatchingCatalogReportsNothing() {
        val reported = mutableListOf<Throwable>()
        PlayCatalog.toCatalog(
            listOf(
                product("annual_30", formattedPrice = "$29.99", priceAmountMicros = 29_990_000),
                product("annual_05", formattedPrice = "$4.99", priceAmountMicros = 4_990_000),
                product("monthly_03", formattedPrice = "$2.99", priceAmountMicros = 2_990_000),
            ),
            Locale.US,
            billingCountry = "US",
            reportMismatch = reported::add,
        )

        assertTrue(reported.isEmpty())
    }

    @Test
    fun rupiahWithoutDecimalsShowsTheMonthlyShareWithoutDecimals() {
        val reported = mutableListOf<Throwable>()
        val catalog = PlayCatalog.toCatalog(
            listOf(product("annual_30", formattedPrice = "Rp179.000", priceAmountMicros = 179_000_000_000, priceCurrencyCode = "IDR")),
            Locale.forLanguageTag("id-ID"),
            billingCountry = "ID",
            reportMismatch = reported::add,
        )

        assertEquals("Rp14.917", catalog.cloudAnnual?.formattedMonthlyPrice)
        assertTrue(reported.isEmpty())
    }

    @Test
    fun aWholeDollarPriceShownWithoutCentsHidesTheMonthlyShare() {
        val price = product("annual_30", formattedPrice = "$30", priceAmountMicros = 30_000_000).option(Locale.US)

        assertNull(price.formattedMonthlyPrice)
    }

    @Test
    fun aPriceWithCentsDoesNotMatchWithoutThem() {
        val price = product("annual_30", formattedPrice = "Rp179.000", priceAmountMicros = 178_999_990_000, priceCurrencyCode = "IDR")
            .option(Locale.forLanguageTag("id-ID"))

        assertNull(price.formattedMonthlyPrice)
    }

    @Test
    fun mismatchesAreReportedOnceWithWhatWeNeedToReproduceThem() {
        val reported = mutableListOf<Throwable>()
        val catalog = PlayCatalog.toCatalog(
            listOf(
                product("annual_30", formattedPrice = "27,99 €", priceAmountMicros = 27_990_000, priceCurrencyCode = "EUR"),
                product("annual_05", formattedPrice = "4,99 €", priceAmountMicros = 4_990_000, priceCurrencyCode = "EUR"),
                product("monthly_03", formattedPrice = "2,99 €", priceAmountMicros = 2_990_000, priceCurrencyCode = "EUR"),
            ),
            Locale.US,
            billingCountry = "US",
            reportMismatch = reported::add,
        )

        assertNull(catalog.cloudAnnual?.formattedMonthlyPrice)
        val message = (reported.single() as PlayCatalog.PriceFormatMismatch).message!!
        assertTrue(message, message.startsWith("2 of 2 Play prices don't match our formatting (locale=en-US billingCountry=US"))
        assertTrue(message, message.contains("annual_30 currency=EUR micros=27990000 play=[27,99 \\u20AC] ours=[\\u20AC27.99]"))
        assertTrue(message, message.contains("annual_05 currency=EUR"))
        assertFalse(message, message.contains("monthly_03"))
    }

    @Test
    fun theFullPriceRoundsHalfUpLikePlay() {
        val price = product("annual_30", formattedPrice = "", priceAmountMicros = 3_995_000).option(Locale.US)

        assertEquals("$4.00", price.formattedPrice)
    }

    @Test
    fun theFullPriceIsNotRoundedUpPastWhatPlayShows() {
        val price = product("annual_30", formattedPrice = "", priceAmountMicros = 3_991_000).option(Locale.US)

        assertEquals("$3.99", price.formattedPrice)
    }

    @Test
    fun aDifferentKindOfSpaceStillMatches() {
        val price = product("annual_30", formattedPrice = "27,99\u202F€", priceAmountMicros = 27_990_000, priceCurrencyCode = "EUR")
            .option(Locale.GERMANY)

        assertEquals("2,34\u00A0€", price.formattedMonthlyPrice)
    }

    @Test
    fun invisibleCharactersAreSpelledOutInTheReport() {
        val reported = mutableListOf<Throwable>()
        PlayCatalog.toCatalog(
            listOf(product("annual_30", formattedPrice = "€\u202F27,99", priceAmountMicros = 27_990_000, priceCurrencyCode = "EUR")),
            Locale.GERMANY,
            billingCountry = "DE",
            reportMismatch = reported::add,
        )

        val message = reported.single().message!!
        assertTrue(message, message.contains("play=[\\u20AC\\u202F27,99] ours=[27,99\\u00A0\\u20AC]"))
    }

    @Test
    fun playsOwnFormattedPriceIsKept() {
        val price = product(
            "annual_30",
            formattedPrice = "€27,99",
            priceAmountMicros = 27_990_000,
            priceCurrencyCode = "EUR",
        ).option(Locale.US)
        assertEquals("€27,99", price.formattedPrice)
        assertEquals("EUR", price.currency)
    }

    @Test
    fun aBlankPlayPriceShowsOursWithTheMonthlyShare() {
        val reported = mutableListOf<Throwable>()
        val catalog = PlayCatalog.toCatalog(
            listOf(product("annual_12", formattedPrice = "", priceAmountMicros = 1_740_000_000, priceCurrencyCode = "JPY")),
            Locale.US,
            billingCountry = "JP",
            reportMismatch = reported::add,
        )

        val price = catalog.price("annual_12")!!
        assertEquals("¥1,740", price.formattedPrice)
        assertEquals("¥145", price.formattedMonthlyPrice)
        assertTrue(reported.isEmpty())
    }

    @Test
    fun theSkuDecidesTheInterval() {
        assertTrue(product("monthly_03").option(Locale.US).isMonthly)
        assertFalse(product("annual_30").option(Locale.US).isMonthly)
    }

    @Test
    fun onlyTheCloudTiersEntitle() {
        assertTrue(product("annual_30").option(Locale.US).entitles)
        assertTrue(product("monthly_03").option(Locale.US).entitles)
        assertFalse(product("annual_10").option(Locale.US).entitles)
        assertFalse(product("monthly_01").option(Locale.US).entitles)
    }

    @Test
    fun trialPeriodsBecomeDays() {
        assertEquals(7, PlayCatalog.periodDays("P7D"))
        assertEquals(7, PlayCatalog.periodDays("P1W"))
        assertEquals(14, PlayCatalog.periodDays("P2W"))
        assertEquals(30, PlayCatalog.periodDays("P1M"))
        assertEquals(365, PlayCatalog.periodDays("P1Y"))
        assertEquals(0, PlayCatalog.periodDays(null))
        assertEquals(0, PlayCatalog.periodDays("nonsense"))
    }

    @Test
    fun theCatalogSplitsCloudFromSupporter() {
        val catalog = PlayCatalog.toCatalog(
            listOf(
                product("annual_30", priceAmountMicros = 30_000_000),
                product("monthly_03", priceAmountMicros = 3_000_000),
                product("annual_05", priceAmountMicros = 5_000_000),
                product("annual_10", priceAmountMicros = 10_000_000),
            ),
            Locale.US,
            billingCountry = "US",
        )
        assertEquals("annual_30", catalog.cloudAnnual?.sku)
        assertEquals("monthly_03", catalog.cloudMonthly?.sku)
        assertEquals(listOf("annual_05", "annual_10"), catalog.supporterRungs.map { it.sku })
    }

    private fun PlayProductInfo.option(locale: Locale): BillingOption =
        PlayCatalog.toCatalog(listOf(this), locale, billingCountry = locale.country).price(productId)!!

    private fun product(
        productId: String,
        formattedPrice: String = "$1.00",
        priceAmountMicros: Long = 1_000_000,
        priceCurrencyCode: String = "USD",
        trialPeriod: String? = null,
    ) = PlayProductInfo(
        productId = productId,
        formattedPrice = formattedPrice,
        priceAmountMicros = priceAmountMicros,
        priceCurrencyCode = priceCurrencyCode,
        trialPeriod = trialPeriod,
    )
}
