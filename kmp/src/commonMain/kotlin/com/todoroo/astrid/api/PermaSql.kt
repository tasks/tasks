/*
 * Copyright (c) 2012 Todoroo Inc
 *
 * See the file "LICENSE" for the full license governing this code.
 */
package com.todoroo.astrid.api

import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.time.endOfDay
import org.tasks.time.minusDays
import org.tasks.time.noon
import org.tasks.time.plusDays

/**
 * PermaSql allows for creating SQL statements that can be saved and used later without dates
 * getting stale. It also allows these values to be used in
 *
 * @author Tim Su <tim></tim>@todoroo.com>
 */
object PermaSql {
    // --- placeholder strings
    /** value to be replaced by end of day as long  */
    const val VALUE_EOD: String = "EOD()" // $NON-NLS-1$

    /** value to be replaced by noon today as long  */
    const val VALUE_NOON: String = "NOON()" // $NON-NLS-1$

    /** value to be replaced by end of day yesterday as long  */
    const val VALUE_EOD_YESTERDAY: String = "EODY()" // $NON-NLS-1$

    /** value to be replaced by end of day tomorrow as long  */
    const val VALUE_EOD_TOMORROW: String = "EODT()" // $NON-NLS-1$

    /** value to be replaced by end of day day after tomorrow as long  */
    const val VALUE_EOD_DAY_AFTER: String = "EODTT()" // $NON-NLS-1$

    /** value to be replaced by end of day next week as long  */
    const val VALUE_EOD_NEXT_WEEK: String = "EODW()" // $NON-NLS-1$

    /** value to be replaced by end of day next 2 weeks as long  */
    const val VALUE_EOD_NEXT_2_WEEKS: String = "EOD2W()" // $NON-NLS-1$

    /** value to be replaced by approximate end of day next month as long  */
    const val VALUE_EOD_NEXT_MONTH: String = "EODM()" // $NON-NLS-1$

    /** value to be replaced by approximate end of day next 3 months as long  */
    const val VALUE_EOD_NEXT_3_MONTHS: String = "EOD3M()" // $NON-NLS-1$

    /** value to be replaced with the current time as long  */
    const val VALUE_NOW: String = "NOW()" // $NON-NLS-1$

    /** value to be replaced by noon yesterday as long  */
    private const val VALUE_NOON_YESTERDAY = "NOONY()" // $NON-NLS-1$

    /** value to be replaced by noon tomorrow as long  */
    private const val VALUE_NOON_TOMORROW = "NOONT()" // $NON-NLS-1$

    /** value to be replaced by noon day after tomorrow as long  */
    private const val VALUE_NOON_DAY_AFTER = "NOONTT()" // $NON-NLS-1$

    /** value to be replaced by noon next week as long  */
    private const val VALUE_NOON_NEXT_WEEK = "NOONW()" // $NON-NLS-1$

    /** value to be replaced by noon next 2 weeks as long  */
    private const val VALUE_NOON_NEXT_2_WEEKS = "NOON2W()" // $NON-NLS-1$

    /** value to be replaced by approximate noon next month as long  */
    private const val VALUE_NOON_NEXT_MONTH = "NOONM()" // $NON-NLS-1$

    /** value to be replaced by approximate noon next 3 months as long  */
    private const val VALUE_NOON_NEXT_3_MONTHS = "NOON3M()" // $NON-NLS-1$

    /** Replace placeholder strings with actual  */
    fun replacePlaceholdersForQuery(value: String): String {
        var value = value
        if (value.contains(VALUE_NOW)) {
            value = value.replace(VALUE_NOW, currentTimeMillis().toString())
        }
        if (value.contains(VALUE_EOD)
            || value.contains(VALUE_EOD_DAY_AFTER)
            || value.contains(VALUE_EOD_NEXT_WEEK)
            || value.contains(VALUE_EOD_NEXT_2_WEEKS)
            || value.contains(VALUE_EOD_TOMORROW)
            || value.contains(VALUE_EOD_YESTERDAY)
            || value.contains(VALUE_EOD_NEXT_MONTH)
            || value.contains(VALUE_EOD_NEXT_3_MONTHS)
        ) {
            value = replaceEodValues(value)
        }
        if (value.contains(VALUE_NOON)
            || value.contains(VALUE_NOON_DAY_AFTER)
            || value.contains(VALUE_NOON_NEXT_WEEK)
            || value.contains(VALUE_NOON_NEXT_2_WEEKS)
            || value.contains(VALUE_NOON_TOMORROW)
            || value.contains(VALUE_NOON_YESTERDAY)
            || value.contains(VALUE_NOON_NEXT_MONTH)
            || value.contains(VALUE_NOON_NEXT_3_MONTHS)
        ) {
            value = replaceNoonValues(value)
        }
        return value
    }

    fun replacePlaceholdersForNewTask(value: String): String {
        var value = value
        if (value.contains(VALUE_NOW)) {
            value = value.replace(VALUE_NOW, currentTimeMillis().toString())
        }
        if (value.contains(VALUE_EOD)
            || value.contains(VALUE_EOD_DAY_AFTER)
            || value.contains(VALUE_EOD_NEXT_WEEK)
            || value.contains(VALUE_EOD_NEXT_2_WEEKS)
            || value.contains(VALUE_EOD_TOMORROW)
            || value.contains(VALUE_EOD_YESTERDAY)
            || value.contains(VALUE_EOD_NEXT_MONTH)
            || value.contains(VALUE_EOD_NEXT_3_MONTHS)
        ) {
            value = replaceEodValues(value, Long::noon)
        }
        if (value.contains(VALUE_NOON)
            || value.contains(VALUE_NOON_DAY_AFTER)
            || value.contains(VALUE_NOON_NEXT_WEEK)
            || value.contains(VALUE_NOON_NEXT_2_WEEKS)
            || value.contains(VALUE_NOON_TOMORROW)
            || value.contains(VALUE_NOON_YESTERDAY)
            || value.contains(VALUE_NOON_NEXT_MONTH)
            || value.contains(VALUE_NOON_NEXT_3_MONTHS)
        ) {
            value = replaceNoonValues(value)
        }
        return value
    }

    private fun replaceEodValues(
        value: String,
        timeOfDay: (Long) -> Long = Long::endOfDay
    ): String {
        val now = currentTimeMillis()
        var value = value
        value = value.replace(VALUE_EOD_YESTERDAY, timeOfDay(now.minusDays(1)).toString())
        value = value.replace(VALUE_EOD, timeOfDay(now).toString())
        value = value.replace(VALUE_EOD_TOMORROW, timeOfDay(now.plusDays(1)).toString())
        value = value.replace(VALUE_EOD_DAY_AFTER, timeOfDay(now.plusDays(2)).toString())
        value = value.replace(VALUE_EOD_NEXT_WEEK, timeOfDay(now.plusDays(7)).toString())
        value = value.replace(VALUE_EOD_NEXT_2_WEEKS, timeOfDay(now.plusDays(14)).toString())
        value = value.replace(VALUE_EOD_NEXT_MONTH, timeOfDay(now.plusDays(30)).toString())
        value = value.replace(VALUE_EOD_NEXT_3_MONTHS, timeOfDay(now.plusDays(90)).toString())
        return value
    }

    private fun replaceNoonValues(value: String): String {
        var value = value
        val time = currentTimeMillis().noon()
        value = value.replace(VALUE_NOON_YESTERDAY, time.minusDays(1).toString())
        value = value.replace(VALUE_NOON, time.toString())
        value = value.replace(VALUE_NOON_TOMORROW, time.plusDays(1).toString())
        value = value.replace(VALUE_NOON_DAY_AFTER, time.plusDays(2).toString())
        value = value.replace(VALUE_NOON_NEXT_WEEK, time.plusDays(7).toString())
        value = value.replace(VALUE_NOON_NEXT_2_WEEKS, time.plusDays(14).toString())
        value = value.replace(VALUE_NOON_NEXT_MONTH, time.plusDays(30).toString())
        value = value.replace(VALUE_NOON_NEXT_3_MONTHS, time.plusDays(90).toString())
        return value
    }
}
