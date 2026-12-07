package org.tasks.kmp

import org.tasks.TasksBuildConfig
import org.tasks.kmp.org.tasks.time.toNSLocale
import kotlinx.datetime.DayOfWeek
import platform.Foundation.NSCalendar
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleIdentifier
import platform.Foundation.NSNumber
import platform.Foundation.ISOCurrencyCodes
import platform.Foundation.NSDecimalNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterCurrencyStyle
import platform.Foundation.NSNumberFormatterRoundCeiling
import platform.Foundation.NSNumberFormatterRoundFloor
import platform.Foundation.NSNumberFormatterDecimalStyle

import platform.Foundation.currentLocale
import platform.UIKit.UIDevice

actual fun formatNumber(number: Int, languageTag: String?): String =
    NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterDecimalStyle
        locale = languageTag.toNSLocale()
    }.stringFromNumber(NSNumber(int = number)) ?: number.toString()

actual fun formatCurrency(
    unscaled: Long,
    scale: Int,
    currencyCode: String,
    roundUp: Boolean,
    languageTag: String?,
): String? {
    val code = currencyCode.uppercase()
    if (!NSLocale.ISOCurrencyCodes.contains(code)) {
        return null
    }
    val amount = NSDecimalNumber(
        mantissa = kotlin.math.abs(unscaled).toULong(),
        exponent = (-scale).toShort(),
        isNegative = unscaled < 0,
    )
    return NSNumberFormatter().apply {
        numberStyle = NSNumberFormatterCurrencyStyle
        locale = languageTag.toNSLocale()
        this.currencyCode = code
        roundingMode = if (roundUp) NSNumberFormatterRoundCeiling else NSNumberFormatterRoundFloor
    }.stringFromNumber(amount)
}

actual val PROD_ID = "+//IDN tasks.org//ios-${TasksBuildConfig.VERSION_CODE}//EN"

actual val DEV_URL: String = IosBuildConfig.DEV_URL

actual fun osDescription(): String =
    UIDevice.currentDevice.let { "${it.systemName} ${it.systemVersion} (${it.model})" }

actual fun languageDisplayName(languageTag: String): String? =
    languageTag
        .takeIf { it.isNotBlank() }
        ?.let { NSLocale(localeIdentifier = it).displayNameForKey(NSLocaleIdentifier, value = it) }
        ?.takeIf { it.isNotBlank() }

actual fun firstDayOfWeek(): DayOfWeek =
    DayOfWeek(((NSCalendar.currentCalendar().firstWeekday.toInt() + 5) % 7) + 1)

actual fun parseLocalizedInteger(text: String?): Int? =
    text?.let {
        NSNumberFormatter().apply {
            numberStyle = NSNumberFormatterDecimalStyle
            locale = NSLocale.currentLocale
        }.numberFromString(it)?.intValue
    }
