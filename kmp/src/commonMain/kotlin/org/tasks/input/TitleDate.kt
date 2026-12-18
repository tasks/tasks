package org.tasks.input

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus

internal data class TitleDate(
    val range: IntRange,
    val date: LocalDate,
    val time: LocalTime?,
)

private val english = DateWords(
    days = listOf("today", "tomorrow"),
    weekdays = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"),
    offset = """in ([1-9][0-9]{0,2}) days?""",
    at = "at",
    on = "on",
)

private val spanish = DateWords(
    days = listOf("hoy", "mañana", "pasado mañana"),
    weekdays = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo"),
    offset = """en ([1-9][0-9]{0,2}) días?""",
    at = "a las?",
    on = "el",
)

private class DateWords(
    val days: List<String>,
    val weekdays: List<String>,
    offset: String,
    at: String,
    on: String,
) {
    val day = Regex(
        """(?:^| )(${days.joinToString("|")}|(?:$on )?(${weekdays.joinToString("|")})|$offset)$""",
        RegexOption.IGNORE_CASE,
    )
    val clock = Regex(
        """(?:^| )((?:$at )?([0-9]{1,2})(?::([0-9]{2}))?(?: ?([ap]m))?)$""",
        RegexOption.IGNORE_CASE,
    )
}

// A second date or an unsupported schedule can make the trailing clock misleading.
private val conflicting = Regex(
    """(?:^| )(today|tomorrow|hoy|mañana|every|cada|until|hasta|next|próximo|""" +
        """(?:in|en) [0-9]+|[0-9]+[/:.-][0-9]+(?:[/:.-][0-9]+)?|[0-9]+ ?[ap]m|""" +
        """${(english.weekdays + spanish.weekdays).joinToString("|")})(?: |$)""",
    RegexOption.IGNORE_CASE,
)
private val ambiguousEnding = Regex(
    """(?:^| )(por la|de la|de|la|pasado|a las?|at|or|o|starting|starts|from|desde|day after|día después de)$""",
    RegexOption.IGNORE_CASE,
)

internal fun parseTitleDate(title: String, language: String, now: LocalDateTime): TitleDate? {
    val words = when (language) {
        "en" -> english
        "es" -> spanish
        else -> return null
    }
    if ('\n' in title || '\r' in title) return null
    val input = title.trimEnd()
    val clock = words.clock.find(input)
    val time = clock?.let {
        val (_, hourText, minuteText, period) = it.destructured
        val hour = hourText.toInt()
        val minute = minuteText.toIntOrNull() ?: 0
        if (minute > 59) return null
        when {
            period.isNotEmpty() && hour in 1..12 ->
                LocalTime(hour % 12 + if (period.startsWith("p", ignoreCase = true)) 12 else 0, minute)
            period.isEmpty() && hour in 0..23 &&
                (minuteText.isNotEmpty() || it.groupValues[1].startsWith("a la", ignoreCase = true)) ->
                LocalTime(hour, minute)
            else -> return null
        }
    }
    val beforeTime = clock?.let { input.take(it.range.first).trimEnd() } ?: input
    val day = words.day.find(beforeTime)
    val first = (day ?: clock)?.groups?.get(1)?.range?.first ?: return null
    val literal = input.take(first).trimEnd()
    if (literal.isBlank() || conflicting.containsMatchIn(literal) || ambiguousEnding.containsMatchIn(literal)) return null

    val days = if (day == null) {
        if (time != null && time > now.time) 0 else 1
    } else {
        val name = day.groupValues[1].lowercase()
        val weekday = words.weekdays.indexOf(day.groupValues[2].lowercase())
        when {
            weekday >= 0 -> {
                val delta = (weekday + 1 - now.dayOfWeek.isoDayNumber).mod(7)
                if (delta == 0 && time != null && time <= now.time) 7 else delta
            }
            name in words.days -> words.days.indexOf(name)
            else -> day.groupValues[3].toIntOrNull() ?: return null
        }
    }
    return TitleDate(first until input.length, now.date.plus(days, DateTimeUnit.DAY), time)
}
