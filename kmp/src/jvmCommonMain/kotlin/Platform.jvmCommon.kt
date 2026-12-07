package org.tasks.kmp

import org.tasks.extensions.parseInteger
import org.tasks.extensions.toLocale
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency

actual fun osDescription(): String =
    "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})"

actual fun languageDisplayName(languageTag: String): String? =
    languageTag
        .takeIf { it.isNotBlank() }
        ?.let { runCatching { java.util.Locale.forLanguageTag(it) }.getOrNull() }
        ?.takeIf { it.language.isNotBlank() }
        ?.let { it.getDisplayName(it) }
        ?.takeIf { it.isNotBlank() }

actual fun firstDayOfWeek(): kotlinx.datetime.DayOfWeek =
    kotlinx.datetime.DayOfWeek(java.time.temporal.WeekFields.of(java.util.Locale.getDefault()).firstDayOfWeek.value)

actual fun formatCurrency(
    unscaled: Long,
    scale: Int,
    currencyCode: String,
    roundUp: Boolean,
    languageTag: String?,
): String? {
    val currency = try {
        Currency.getInstance(currencyCode.uppercase())
    } catch (e: IllegalArgumentException) {
        return null
    }
    val digits = if (scale == 0) 0 else currency.defaultFractionDigits.coerceAtLeast(0)
    return NumberFormat.getCurrencyInstance(languageTag.toLocale()).apply {
        this.currency = currency
        minimumFractionDigits = digits
        maximumFractionDigits = digits
        roundingMode = if (roundUp) RoundingMode.CEILING else RoundingMode.FLOOR
    }.format(BigDecimal.valueOf(unscaled, scale))
}

actual fun parseLocalizedInteger(text: String?): Int? = java.util.Locale.getDefault().parseInteger(text)
