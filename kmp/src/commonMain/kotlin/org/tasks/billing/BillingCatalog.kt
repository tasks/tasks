package org.tasks.billing

import org.tasks.kmp.formatCurrency
import kotlin.math.abs
import kotlin.math.roundToInt

const val DEFAULT_NAME_YOUR_PRICE = 12

data class BillingCatalog(
    val cloud: List<BillingOption> = emptyList(),
    val support: List<BillingOption> = emptyList(),
) {
    val isEmpty: Boolean get() = cloud.isEmpty() && support.isEmpty()

    val cloudMonthly: BillingOption? get() = cloud.firstOrNull { it.isMonthly }

    val cloudAnnual: BillingOption? get() = cloud.firstOrNull { !it.isMonthly }

    fun price(sku: String?): BillingOption? =
        (cloud + support).firstOrNull { it.sku == sku }

    val supporterRungs: List<BillingOption> = support.filterNot { it.isMonthly }
        .sortedWith(compareBy({ it.rungDollars }, { it.amountCents }))

    fun supporterRungAt(position: Float): BillingOption? {
        val rungs = supporterRungs
        return if (rungs.isEmpty()) {
            null
        } else {
            rungs[position.roundToInt().coerceIn(0, rungs.lastIndex)]
        }
    }

    fun supporterRungFor(dollars: Int?): Int {
        val rungs = supporterRungs
        val tier = dollars ?: DEFAULT_NAME_YOUR_PRICE
        return rungs.indexOfFirst { it.rungDollars >= tier }
            .takeIf { it >= 0 }
            ?: rungs.lastIndex
    }

    fun supporterMonthlyFor(rung: BillingOption): BillingOption? =
        support.firstOrNull { it.isMonthly && it.rungDollars == rung.rungDollars }

    companion object {
        fun from(prices: List<BillingOption>): BillingCatalog {
            val (cloud, support) = prices
                .sortedWith(compareByDescending<BillingOption> { it.isMonthly }.thenBy { it.amountCents })
                .partition { it.entitles }
            return BillingCatalog(cloud = cloud, support = support)
        }
    }
}

data class BillingOption(
    val priceId: String,
    val sku: String,
    val amountCents: Int,
    val currency: String = "USD",
    val interval: String = INTERVAL_YEAR,
    val entitles: Boolean = false,
    val trialDays: Int = 0,
    val formatted: String? = null,
    val formattedMonthly: String? = null,
) {
    val isMonthly: Boolean get() = interval == INTERVAL_MONTH

    internal val rungDollars: Int =
        SubscriptionSkus.subscriptionPrice(sku) ?: ((amountCents + 99) / 100)

    val formattedPrice: String get() = formatted ?: formatAmount(amountCents, currency)

    val formattedMonthlyPrice: String?
        get() = when {
            isMonthly -> formattedPrice
            formatted != null -> formattedMonthly
            else -> formatAmount((amountCents + MONTHS_PER_YEAR - 1) / MONTHS_PER_YEAR, currency)
        }

    companion object {
        const val INTERVAL_MONTH = "month"
        const val INTERVAL_YEAR = "year"
        internal const val MONTHS_PER_YEAR = 12
    }
}

internal fun formatAmount(
    minorUnits: Int,
    currency: String,
    languageTag: String? = null,
    roundUp: Boolean = true,
): String {
    val code = currency.uppercase()
    val scale = if (code in ZERO_DECIMAL_CURRENCIES) 0 else 2
    return formatCurrency(minorUnits.toLong(), scale, code, roundUp, languageTag)
        ?: "${plainAmount(minorUnits, scale)} $code"
}

private fun plainAmount(minorUnits: Int, scale: Int): String {
    if (scale == 0) {
        return minorUnits.toString()
    }
    val sign = if (minorUnits < 0) "-" else ""
    val magnitude = abs(minorUnits)
    return "$sign${magnitude / 100}.${(magnitude % 100).toString().padStart(2, '0')}"
}

private val ZERO_DECIMAL_CURRENCIES = setOf(
    "BIF", "CLP", "DJF", "GNF", "JPY", "KMF", "KRW", "MGA",
    "PYG", "RWF", "VND", "VUV", "XAF", "XOF", "XPF",
)
