package org.tasks.input

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TitleDateTest {
    private val now = LocalDateTime(2026, 12, 16, 10, 15)

    private fun checkDate(language: String, title: String, suffix: String, day: Int, time: LocalTime? = null) {
        val input = "$title $suffix"
        val result = assertNotNull(parseTitleDate(input, language, now), input)
        assertEquals(LocalDate(2026, 12, day), result.date, input)
        assertEquals(time, result.time, input)
        assertEquals(suffix, input.substring(result.range))
        assertEquals(title, input.take(result.range.first).trimEnd())
    }

    @Test
    fun standaloneTimeUsesNextOccurrence() {
        checkDate("en", "trash", "9am", 17, LocalTime(9, 0))
        checkDate("en", "trash", "9:10 PM", 16, LocalTime(21, 10))
        checkDate("es", "basura", "a las 9", 17, LocalTime(9, 0))
        checkDate("en", "call", "12am", 17, LocalTime(0, 0))
        checkDate("es", "llamar", "12pm", 16, LocalTime(12, 0))
        checkDate("en", "call", "14:30", 16, LocalTime(14, 30))
    }

    @Test
    fun keepsOriginalOffsetsAndCombinesDayWithTime() {
        checkDate("en", "🥛 Buy  milk", "Tomorrow at 9am", 17, LocalTime(9, 0))
        checkDate("en", "Turn on", "tomorrow", 17)
        checkDate("en", "Call Ana", "today", 16)
        checkDate("es", "Sacar basura", "mañana a las 09:00", 17, LocalTime(9, 0))
        checkDate("es", "Llamar a Ana", "pasado mañana", 18)
        checkDate("es", "Llamar", "hoy a las 9", 16, LocalTime(9, 0))
    }

    @Test
    fun relativeDaysAndWeekdays() {
        checkDate("en", "Call", "in 3 days", 19)
        checkDate("es", "Llamar", "en 3 días", 19)
        checkDate("en", "Jog", "Friday 5pm", 18, LocalTime(17, 0))
        checkDate("en", "Jog", "on Friday at 5pm", 18, LocalTime(17, 0))
        checkDate("es", "Correr", "el viernes a las 17:00", 18, LocalTime(17, 0))
        checkDate("es", "Nadar", "MIÉRCOLES", 16)
        checkDate("es", "Entrenar", "miércoles a las 9", 23, LocalTime(9, 0))
        checkDate("en", "Run", "Wednesday", 16)
    }

    @Test
    fun leavesAmbiguousAndUnsupportedInputAlone() {
        for (input in listOf(
            "9am", "tomorrow 9am", "tomorrow", "Call May", "Read 1984", "Read #3999",
            "Plan dinner", "Review weekly report", "Move Friday to Monday", "Call today or tomorrow",
            "Jog every Monday at 9am", "start from tomorrow", "Call at 9", "Call 13pm", "Call 25:00",
            "Call tomorrow 25:00", "Buy @tomorrow", "https://example.com/03/04", "Call `tomorrow`",
            "Sacar basura mañana a las 09:00", "Call tomorrow\nsecond line", "Call tomorrow 9am 5pm",
            "call in 1 month at 7pm", "Watch The Day After Tomorrow", "Call 03/04 at 7pm",
            "Call tomorrow\n", "Call in 3 days at 9", "Pay 2026-12-22 at 10am",
        )) assertNull(parseTitleDate(input, "en", now), input)
        for (input in listOf(
            "Correr cada lunes", "Por la mañana", "Leer el informe de mañana", "Call tomorrow 09:00",
            "Correr en 2 semanas a las 9",
        )) {
            assertNull(parseTitleDate(input, "es", now), input)
        }
        assertNull(parseTitleDate("Call tomorrow", "fr", now))
    }
}
