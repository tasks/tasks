package org.tasks.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tasks.time.DateTime
import org.tasks.ui.TaskEditViewModel.Companion.normalizeStartDate
import org.tasks.ui.TaskEditViewModel.Companion.stripCarriageReturns

class TaskEditViewModelTest {
    @Test
    fun replaceCRLF() {
        assertEquals("aaa\nbbb", "aaa\r\nbbb".stripCarriageReturns())
    }

    @Test
    fun replaceCR() {
        assertEquals("aaa\nbbb", "aaa\rbbb".stripCarriageReturns())
    }

    @Test
    fun dontReplaceLF() {
        assertEquals("aaa\nbbb", "aaa\nbbb".stripCarriageReturns())
    }

    @Test
    fun stripCarriageReturnOnNull() {
        assertNull((null as String?).stripCarriageReturns())
    }

    @Test
    fun dueTimeOnAllDayDueSurvives() {
        val noon = DateTime(2021, 2, 4, 12, 0, 0, 0).millis
        assertEquals(noon, normalizeStartDate(noon))
    }

    @Test
    fun noStartDateStaysZero() {
        assertEquals(0L, normalizeStartDate(0L))
    }

    @Test
    fun markedTimeIsNormalized() {
        assertEquals(
            DateTime(2021, 2, 4, 15, 30, 1, 0).millis,
            normalizeStartDate(DateTime(2021, 2, 4, 15, 30, 45, 789).millis),
        )
    }

    @Test
    fun unmarkedStartOfDayIsUnchanged() {
        val midnight = DateTime(2021, 2, 4, 0, 0, 0, 0).millis
        assertEquals(midnight, normalizeStartDate(midnight))
    }
}
