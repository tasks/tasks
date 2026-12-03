package org.tasks.billing

import co.touchlab.kermit.Logger
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

data class PlayProductInfo(
    val productId: String,
    val formattedPrice: String,
    val priceAmountMicros: Long,
    val priceCurrencyCode: String,
    val trialPeriod: String? = null,
)

object PlayCatalog {
    val ALL_SKUS: List<String> =
        SubscriptionSkus.SUPPORTER_LADDER.map { SubscriptionSkus.sku(it) }
            .plus((1..SubscriptionSkus.CLOUD_MONTHLY_FLOOR).map { SubscriptionSkus.sku(it, monthly = true) })
            .plus(SubscriptionSkus.sku(SubscriptionSkus.CLOUD_ANNUAL_FLOOR))

    private val PERIOD = Regex("^P(?:(\\d+)Y)?(?:(\\d+)M)?(?:(\\d+)W)?(?:(\\d+)D)?$")

    fun periodDays(period: String?): Int {
        val match = period?.let { PERIOD.matchEntire(it) } ?: return 0
        val (years, months, weeks, days) = match.destructured
        return years.toIntOrZero() * 365 +
                months.toIntOrZero() * 30 +
                weeks.toIntOrZero() * 7 +
                days.toIntOrZero()
    }

    fun toCatalog(
        products: List<PlayProductInfo>,
        locale: Locale,
        billingCountry: String,
        reportMismatch: (Throwable) -> Unit = {},
    ): BillingCatalog {
        val mismatches = mutableListOf<String>()
        val options = products.map { product -> product.toBillingOption(locale) { mismatches += it } }
        if (mismatches.isNotEmpty()) {
            val checked = products.count { !SubscriptionSkus.isMonthly(it.productId) }
            val mismatch = PriceFormatMismatch(
                "${mismatches.size} of $checked Play prices don't match our formatting " +
                        "(locale=${locale.toLanguageTag()} billingCountry=$billingCountry app=${Locale.getDefault().toLanguageTag()}):\n" +
                        mismatches.joinToString("\n")
            )
            Logger.w(mismatch, TAG) { "Hiding the per-month price of mismatched annual prices" }
            reportMismatch(mismatch)
        }
        return BillingCatalog.from(options)
    }

    class PriceFormatMismatch(message: String) : IllegalStateException(message)

    private fun PlayProductInfo.toBillingOption(locale: Locale, onMismatch: (String) -> Unit): BillingOption {
        val monthly = SubscriptionSkus.isMonthly(productId)
        val amount = BigDecimal.valueOf(priceAmountMicros, 6)
        val monthlyAmount = BigDecimal.valueOf(priceAmountMicros / BillingOption.MONTHS_PER_YEAR, 6)
        val wholeUnits = amount.remainder(BigDecimal.ONE).signum() == 0 && monthlyAmount >= WHOLE_UNITS_MINIMUM
        val formatters = formatters(locale, wholeUnits)
        val ours = formatters.firstOrNull()?.format(amount)
        val formatter = when {
            monthly -> null
            formattedPrice.isBlank() -> formatters.firstOrNull()
            else -> formatters.firstOrNull { it.format(amount).spacesNormalized() == formattedPrice.spacesNormalized() }
        }
        if (!monthly && formatter == null) {
            onMismatch(
                "$productId currency=$priceCurrencyCode micros=$priceAmountMicros " +
                        "play=[${formattedPrice.escaped()}] ours=[${ours?.escaped()}]"
            )
        }
        return BillingOption(
            priceId = productId,
            sku = productId,
            amountCents = (priceAmountMicros / MICROS_PER_CENT).toInt(),
            currency = priceCurrencyCode,
            interval = if (monthly) BillingOption.INTERVAL_MONTH else BillingOption.INTERVAL_YEAR,
            entitles = SubscriptionSkus.isTasksSubscription(productId),
            trialDays = periodDays(trialPeriod),
            formatted = formattedPrice.takeIf { it.isNotBlank() } ?: ours,
            formattedMonthly = formatter?.format(monthlyAmount),
        )
    }

    private fun PlayProductInfo.formatters(locale: Locale, wholeUnits: Boolean): List<NumberFormat> {
        val currency = try {
            Currency.getInstance(priceCurrencyCode)
        } catch (_: IllegalArgumentException) {
            return emptyList()
        }
        val defaultDigits = currency.defaultFractionDigits.coerceAtLeast(0)
        return listOfNotNull(defaultDigits, 0.takeIf { wholeUnits }).distinct().map { digits ->
            NumberFormat.getCurrencyInstance(locale).apply {
                this.currency = currency
                minimumFractionDigits = digits
                maximumFractionDigits = digits
                roundingMode = RoundingMode.HALF_UP
            }
        }
    }

    private fun String.spacesNormalized(): String = map { if (it.isWhitespace()) ' ' else it }.joinToString("")

    private fun String.escaped(): String = buildString {
        this@escaped.forEach { c ->
            if (c.code in 0x20..0x7E) append(c) else append("\\u%04X".format(c.code))
        }
    }

    private const val TAG = "PlayCatalog"

    private const val MICROS_PER_CENT = 10_000L

    private val WHOLE_UNITS_MINIMUM = BigDecimal(100)

    private fun String.toIntOrZero() = toIntOrNull() ?: 0
}
