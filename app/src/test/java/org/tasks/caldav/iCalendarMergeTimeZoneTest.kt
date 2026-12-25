@file:Suppress("ClassName")

package org.tasks.caldav

import com.natpryce.makeiteasy.MakeItEasy.with
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.TestUtilities.withTZ
import org.tasks.icalendar.VTodo
import org.tasks.makers.TaskMaker
import org.tasks.makers.TaskMaker.newTask
import org.tasks.makers.iCalMaker.DUE_DATE
import org.tasks.makers.iCalMaker.START_DATE
import org.tasks.makers.iCalMaker.newIcal
import org.tasks.time.DateTime
import java.util.TimeZone

class iCalendarMergeTimeZoneTest {
    @Test
    fun remoteUpdatesDueDateAfterChangingTimeZone() {
        lateinit var task: org.tasks.data.entity.Task
        lateinit var base: VTodo

        withTZ(NEW_YORK) {
            val aug30 = DateTime(2026, 8, 30, 0, 0)
            task = newTask(with(TaskMaker.DUE_DATE, aug30))
            base = newIcal(with(DUE_DATE, aug30))
        }

        withTZ(CHICAGO) {
            task.applyRemote(
                remote = newIcal(with(DUE_DATE, DateTime(2026, 8, 31, 0, 0))),
                local = base,
            )

            assertEquals(DateTime(2026, 8, 31, 12, 0).millis, task.dueDate)
        }
    }

    @Test
    fun remoteUpdatesDueDateSameTimeZone() {
        withTZ(CHICAGO) {
            val aug30 = DateTime(2026, 8, 30, 0, 0)
            val task = newTask(with(TaskMaker.DUE_DATE, aug30))

            task.applyRemote(
                remote = newIcal(with(DUE_DATE, DateTime(2026, 8, 31, 0, 0))),
                local = newIcal(with(DUE_DATE, aug30)),
            )

            assertEquals(DateTime(2026, 8, 31, 12, 0).millis, task.dueDate)
        }
    }

    @Test
    fun remoteUpdatesStartDateAfterChangingTimeZone() {
        lateinit var task: org.tasks.data.entity.Task
        lateinit var base: VTodo

        withTZ(NEW_YORK) {
            val aug30 = DateTime(2026, 8, 30, 0, 0)
            task = newTask(with(TaskMaker.START_DATE, aug30))
            base = newIcal(with(START_DATE, aug30))
        }

        withTZ(CHICAGO) {
            task.applyRemote(
                remote = newIcal(with(START_DATE, DateTime(2026, 8, 31, 0, 0))),
                local = base,
            )

            assertEquals(DateTime(2026, 8, 31, 0, 0).millis, task.hideUntil)
        }
    }

    @Test
    fun remoteUpdatesStartDateSameTimeZone() {
        withTZ(CHICAGO) {
            val aug30 = DateTime(2026, 8, 30, 0, 0)
            val task = newTask(with(TaskMaker.START_DATE, aug30))

            task.applyRemote(
                remote = newIcal(with(START_DATE, DateTime(2026, 8, 31, 0, 0))),
                local = newIcal(with(START_DATE, aug30)),
            )

            assertEquals(DateTime(2026, 8, 31, 0, 0).millis, task.hideUntil)
        }
    }

    @Test
    fun localStartDateEditIsNotOverwritten() {
        withTZ(CHICAGO) {
            val task = newTask(with(TaskMaker.START_DATE, DateTime(2026, 8, 30, 0, 0)))

            task.applyRemote(
                remote = newIcal(with(START_DATE, DateTime(2026, 9, 1, 0, 0))),
                local = newIcal(with(START_DATE, DateTime(2026, 8, 29, 0, 0))),
            )

            assertEquals(DateTime(2026, 8, 30, 0, 0).millis, task.hideUntil)
        }
    }

    @Test
    fun noonPinnedStartStaysAtNoonOnDstTransitionDay() {
        withTZ(CHICAGO) {
            val nov1 = DateTime(2026, 11, 1, 0, 0) // clocks fall back at 2am
            val noon = DateTime(2026, 11, 1, 12, 0).millis
            val echo = newIcal(with(DUE_DATE, nov1), with(START_DATE, nov1))
            val task = newTask(with(TaskMaker.DUE_DATE, nov1)).apply { hideUntil = dueDate }

            // cached VTODO (CalDAV)
            task.applyRemote(remote = echo, local = echo)

            assertEquals(noon, task.dueDate)
            assertEquals(task.dueDate, task.hideUntil)

            // no cached VTODO (OpenTasks)
            task.applyRemote(remote = echo, local = null)

            assertEquals(noon, task.dueDate)
            assertEquals(task.dueDate, task.hideUntil)
        }
    }

    companion object {
        private val NEW_YORK: TimeZone = TimeZone.getTimeZone("America/New_York")
        private val CHICAGO: TimeZone = TimeZone.getTimeZone("America/Chicago")
    }
}
