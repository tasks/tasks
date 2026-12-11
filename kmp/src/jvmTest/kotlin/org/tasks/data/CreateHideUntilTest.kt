package org.tasks.data

import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.data.entity.Task
import org.tasks.time.DateTime
import org.tasks.time.minusDays
import org.tasks.time.startOfDay

class CreateHideUntilTest {

    private val dueNoon = DateTime(2021, 2, 4, 12, 0).millis
    private val dueWithTime = DateTime(2021, 2, 4, 15, 30, 1).millis

    @Test
    fun dueTimeWithAllDayDueReturnsDueDate() {
        val task = Task(dueDate = dueNoon)
        assertEquals(dueNoon, task.createHideUntil(Task.HIDE_UNTIL_DUE_TIME, 0))
    }

    @Test
    fun dueTimeWithTimedDueReturnsDueDate() {
        val task = Task(dueDate = dueWithTime)
        assertEquals(dueWithTime, task.createHideUntil(Task.HIDE_UNTIL_DUE_TIME, 0))
    }

    @Test
    fun dueTimeWithUnsetDueReturnsZero() {
        val task = Task(dueDate = 0)
        assertEquals(0L, task.createHideUntil(Task.HIDE_UNTIL_DUE_TIME, 0))
    }

    @Test
    fun dueDateWithAllDayDueReturnsStartOfDay() {
        val task = Task(dueDate = dueNoon)
        assertEquals(dueNoon.startOfDay(), task.createHideUntil(Task.HIDE_UNTIL_DUE, 0))
    }

    @Test
    fun dueDateWithTimedDueReturnsStartOfDay() {
        val task = Task(dueDate = dueWithTime)
        assertEquals(dueWithTime.startOfDay(), task.createHideUntil(Task.HIDE_UNTIL_DUE, 0))
    }

    @Test
    fun dayBeforeDueSanity() {
        val task = Task(dueDate = dueNoon)
        assertEquals(dueNoon.startOfDay().minusDays(1), task.createHideUntil(Task.HIDE_UNTIL_DAY_BEFORE, 0))
    }
}
