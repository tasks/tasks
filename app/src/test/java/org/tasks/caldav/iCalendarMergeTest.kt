@file:Suppress("ClassName")

package org.tasks.caldav

import com.natpryce.makeiteasy.MakeItEasy.with
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.createDueDate
import org.tasks.data.entity.Task.Companion.URGENCY_SPECIFIC_DAY
import org.tasks.data.entity.Task.Priority.Companion.HIGH
import org.tasks.data.entity.Task.Priority.Companion.LOW
import org.tasks.data.entity.Task.Priority.Companion.MEDIUM
import org.tasks.date.DateTimeUtils.newDateTime
import org.tasks.icalendar.TodoStatus
import org.tasks.makers.CaldavTaskMaker.REMOTE_PARENT
import org.tasks.makers.CaldavTaskMaker.newCaldavTask
import org.tasks.makers.TaskMaker
import org.tasks.makers.TaskMaker.COMPLETION_TIME
import org.tasks.makers.TaskMaker.CREATION_TIME
import org.tasks.makers.TaskMaker.newTask
import org.tasks.makers.iCalMaker
import org.tasks.makers.iCalMaker.COLLAPSED
import org.tasks.makers.iCalMaker.COMPLETED_AT
import org.tasks.makers.iCalMaker.CREATED_AT
import org.tasks.makers.iCalMaker.DESCRIPTION
import org.tasks.makers.iCalMaker.DT_STAMP
import org.tasks.makers.iCalMaker.DUE_DATE
import org.tasks.makers.iCalMaker.DUE_TIME
import org.tasks.makers.iCalMaker.LAST_MODIFIED
import org.tasks.makers.iCalMaker.PARENT
import org.tasks.makers.iCalMaker.PRIORITY
import org.tasks.makers.iCalMaker.RRULE
import org.tasks.makers.iCalMaker.START_DATE
import org.tasks.makers.iCalMaker.START_TIME
import org.tasks.makers.iCalMaker.STATUS
import org.tasks.makers.iCalMaker.TITLE
import org.tasks.makers.iCalMaker.newIcal
import org.tasks.time.DateTime

class iCalendarMergeTest {
    @Test
    fun applyTitleNewTask() =
        newTask()
            .applyRemote(
                remote = newIcal(with(TITLE, "Title")),
                local = null
            )
            .let {
                assertEquals("Title", it.title)
            }

    @Test
    fun remoteUpdatedTitle() =
        newTask(with(TaskMaker.TITLE, "Title"))
            .applyRemote(
                remote = newIcal(with(TITLE, "Title2")),
                local = newIcal(with(TITLE, "Title")),
            )
            .let {
                assertEquals("Title2", it.title)
            }

    @Test
    fun localBeatsRemoteTitle() =
        newTask(with(TaskMaker.TITLE, "Title3"))
            .applyRemote(
                remote = newIcal(with(TITLE, "Title2")),
                local = newIcal(with(TITLE, "Title")),
            )
            .let {
                assertEquals("Title3", it.title)
            }

    @Test
    fun remoteRemovesTitle() =
        newTask(with(TaskMaker.TITLE, "Title"))
            .applyRemote(
                remote = newIcal(with(TITLE, null as String?)),
                local = newIcal(with(TITLE, "Title")),
            )
            .let {
                assertNull(it.title)
            }

    @Test
    fun localRemovesTitle() =
        newTask(with(TaskMaker.TITLE, null as String?))
            .applyRemote(
                remote = newIcal(with(TITLE, "Title")),
                local = newIcal(with(TITLE, "Title"))
            )
            .let {
                assertNull(it.title)
            }

    @Test
    fun applyNewDescription() =
        newTask()
            .applyRemote(
                remote = newIcal(with(DESCRIPTION, "Description")),
                local = null
            )
            .let {
                assertEquals("Description", it.notes)
            }

    @Test
    fun localBeatsRemoteDescription() =
        newTask(with(TaskMaker.DESCRIPTION, "Description3"))
            .applyRemote(
                remote = newIcal(with(DESCRIPTION, "Description2")),
                local = newIcal(with(DESCRIPTION, "Description"))
            )
            .let {
                assertEquals("Description3", it.notes)
            }

    @Test
    fun remoteUpdatesDescription() {
        newTask(with(TaskMaker.DESCRIPTION, "Description"))
            .applyRemote(
                remote = newIcal(with(DESCRIPTION, "Description2")),
                local = newIcal(with(DESCRIPTION, "Description"))
            )
            .let {
                assertEquals("Description2", it.notes)
            }
    }

    @Test
    fun localRemovedDescription() =
        newTask(with(TaskMaker.DESCRIPTION, null as String?))
            .applyRemote(
                remote = newIcal(with(DESCRIPTION, "Description")),
                local = newIcal(with(DESCRIPTION, "Description"))
            )
            .let {
                assertNull(it.notes)
            }

    @Test
    fun remoteRemovedDescription() =
        newTask(with(TaskMaker.DESCRIPTION, "Description"))
            .applyRemote(
                remote = newIcal(with(DESCRIPTION, null as String?)),
                local = newIcal(with(DESCRIPTION, "Description"))
            )
            .let {
                assertNull(it.notes)
            }

    @Test
    fun applyPriorityNewTask() =
        newTask(with(TaskMaker.PRIORITY, HIGH))
            .applyRemote(
                remote = newIcal(with(PRIORITY, 5)),
                local = null
            )
            .let {
                assertEquals(MEDIUM, it.priority)
            }

    @Test
    fun localUpdatedPriority() =
        newTask(with(TaskMaker.PRIORITY, LOW))
            .applyRemote(
                remote = newIcal(with(PRIORITY, 5)),
                local = newIcal(with(PRIORITY, 5))
            )
            .let {
                assertEquals(LOW, it.priority)
            }

    @Test
    fun remoteUpdatedPriority() =
        newTask(with(TaskMaker.PRIORITY, MEDIUM))
            .applyRemote(
                remote = newIcal(with(PRIORITY, 1)),
                local = newIcal(with(PRIORITY, 5))
            )
            .let {
                assertEquals(HIGH, it.priority)
            }

    @Test
    fun localBeatsRemotePriority() =
        newTask(with(TaskMaker.PRIORITY, HIGH))
            .applyRemote(
                remote = newIcal(with(PRIORITY, 1)),
                local = newIcal(with(PRIORITY, 5))
            )
            .let {
                assertEquals(HIGH, it.priority)
            }

    @Test
    fun dueDateNewTask() {
        val due = newDateTime()
        newTask()
            .applyRemote(
                remote = newIcal(with(DUE_DATE, due)),
                local = null
            )
            .let {
                assertEquals(due.allDay(), it.dueDate)
            }
    }

    @Test
    fun remoteAddsDueDate() {
        val due = newDateTime()
        newTask()
            .applyRemote(
                remote = newIcal(with(DUE_DATE, due)),
                local = newIcal()
            )
            .let {
                assertEquals(due.allDay(), it.dueDate)
            }
    }

    @Test
    fun remoteUpdatesDueDate() {
        val due = newDateTime()
        newTask(with(TaskMaker.DUE_DATE, due))
            .applyRemote(
                remote = newIcal(with(DUE_DATE, due.plusDays(1))),
                local = newIcal(with(DUE_DATE, due))
            )
            .let {
                assertEquals(due.plusDays(1).allDay(), it.dueDate)
            }
    }

    @Test
    fun remoteRemovesDueDate() {
        val due = newDateTime()
        newTask(with(TaskMaker.DUE_DATE, due))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(with(DUE_DATE, due))
            )
            .let {
                assertEquals(0, it.dueDate)
            }
    }

    @Test
    fun localRemovesDueDate() {
        val due = newDateTime()
        newTask()
            .applyRemote(
                remote = newIcal(with(DUE_DATE, due)),
                local = newIcal(with(DUE_DATE, due))
            )
            .let {
                assertEquals(0, it.dueDate)
            }
    }

    @Test
    fun localBeatsRemoteDueDate() {
        val due = newDateTime()
        newTask(with(TaskMaker.DUE_DATE, due.plusDays(2)))
            .applyRemote(
                remote = newIcal(with(DUE_DATE, due.plusDays(1))),
                local = newIcal(with(DUE_DATE, due))
            )
            .let {
                assertEquals(due.plusDays(2).allDay(), it.dueDate)
            }
    }

    @Test
    fun startDateNewTask() {
        val start = newDateTime()
        newTask()
            .applyRemote(
                remote = newIcal(with(START_DATE, start)),
                local = null
            )
            .let {
                assertEquals(start.startOfDay().millis, it.hideUntil)
            }
    }

    @Test
    fun remoteAddsStartDate() {
        val start = newDateTime()
        newTask()
            .applyRemote(
                remote = newIcal(with(START_DATE, start)),
                local = newIcal()
            )
            .let {
                assertEquals(start.startOfDay().millis, it.hideUntil)
            }
    }

    @Test
    fun remoteUpdatesStartDate() {
        val start = newDateTime()
        newTask(with(TaskMaker.START_DATE, start))
            .applyRemote(
                remote = newIcal(with(START_DATE, start.plusDays(1))),
                local = newIcal(with(START_DATE, start))
            )
            .let {
                assertEquals(start.plusDays(1).startOfDay().millis, it.hideUntil)
            }
    }

    @Test
    fun remoteRemovesStartDate() {
        val start = newDateTime()
        newTask(with(TaskMaker.START_DATE, start))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(with(START_DATE, start))
            )
            .let {
                assertEquals(0, it.hideUntil)
            }
    }

    @Test
    fun localRemovesStartDate() {
        val start = newDateTime()
        newTask()
            .applyRemote(
                remote = newIcal(with(START_DATE, start)),
                local = newIcal(with(START_DATE, start))
            )
            .let {
                assertEquals(0, it.hideUntil)
            }
    }

    @Test
    fun localBeatsRemoteStartDate() {
        val start = newDateTime()
        newTask(with(TaskMaker.START_DATE, start.plusDays(2)))
            .applyRemote(
                remote = newIcal(with(START_DATE, start.plusDays(1))),
                local = newIcal(with(START_DATE, start))
            )
            .let {
                assertEquals(start.plusDays(2).startOfDay().millis, it.hideUntil)
            }
    }

    @Test
    fun datePairEchoKeepsStartDateAtNoon() {
        val due = newDateTime()
        val echo = newIcal(with(DUE_DATE, due), with(START_DATE, due))

        // cached VTODO (CalDAV)
        newNoonPinnedTask(due)
            .applyRemote(remote = echo, local = echo)
            .assertNoonPin(due.allDay())

        // no cached VTODO (OpenTasks), repeated
        val task = newNoonPinnedTask(due)
        repeat(2) {
            task.applyRemote(remote = echo, local = null).assertNoonPin(due.allDay())
        }
    }

    @Test
    fun pairedDateMoveKeepsStartDateAtNoon() {
        val due = newDateTime()
        val moved = due.plusDays(3)
        val remote = newIcal(with(DUE_DATE, moved), with(START_DATE, moved))

        // cached VTODO (CalDAV)
        newNoonPinnedTask(due)
            .applyRemote(remote = remote, local = newIcal(with(DUE_DATE, due), with(START_DATE, due)))
            .assertNoonPin(moved.allDay())

        // no cached VTODO (OpenTasks), repeated
        val task = newNoonPinnedTask(due)
        repeat(2) {
            task.applyRemote(remote = remote, local = null).assertNoonPin(moved.allDay())
        }
    }

    @Test
    fun remoteStartDateMoveAppliesToNoonPinnedTask() {
        val due = newDateTime()
        val start = due.plusDays(2)
        val remote = newIcal(with(DUE_DATE, due), with(START_DATE, start))

        // cached VTODO (CalDAV)
        newNoonPinnedTask(due)
            .applyRemote(remote = remote, local = newIcal(with(DUE_DATE, due), with(START_DATE, due)))
            .let {
                assertEquals(due.allDay(), it.dueDate)
                assertEquals(start.startOfDay().millis, it.hideUntil)
            }

        // no cached VTODO (OpenTasks)
        newNoonPinnedTask(due)
            .applyRemote(remote = remote, local = null)
            .let {
                assertEquals(due.allDay(), it.dueDate)
                assertEquals(start.startOfDay().millis, it.hideUntil)
            }
    }

    @Test
    fun remoteRemovesStartDateFromNoonPinnedTask() {
        val due = newDateTime()
        val remote = newIcal(with(DUE_DATE, due))

        // cached VTODO (CalDAV)
        newNoonPinnedTask(due)
            .applyRemote(remote = remote, local = newIcal(with(DUE_DATE, due), with(START_DATE, due)))
            .let {
                assertEquals(due.allDay(), it.dueDate)
                assertEquals(0L, it.hideUntil)
            }

        // no cached VTODO (OpenTasks)
        newNoonPinnedTask(due)
            .applyRemote(remote = remote, local = null)
            .let {
                assertEquals(due.allDay(), it.dueDate)
                assertEquals(0L, it.hideUntil)
            }
    }

    @Test
    fun localNoonStartDateBeatsRemoteDatePair() {
        val due = newDateTime()
        val nextDay = due.plusDays(1)

        // the base day sits next to the pinned day: a matcher accepting both days would
        // treat the remote start as authoritative and overwrite the local edit
        newNoonPinnedTask(due)
            .applyRemote(
                remote = newIcal(with(DUE_DATE, nextDay), with(START_DATE, nextDay)),
                local = newIcal(with(DUE_DATE, nextDay), with(START_DATE, nextDay)),
            )
            .assertNoonPin(due.allDay())
    }

    @Test
    fun rejectedRemoteDueKeepsLocalNoonPinnedStart() {
        val start = newDateTime()
        val baseDue = start.plusDays(2)
        // cached base: an independent DATE start S and a different DATE due X
        val base = newIcal(with(START_DATE, start), with(DUE_DATE, baseDue))
        // local: the due was moved to S and "Due time" picked, not yet pushed
        val task = newNoonPinnedTask(start)
        val pinnedStart = task.hideUntil
        // remote: the dates as in the base, another field changed
        val remote = newIcal(with(START_DATE, start), with(DUE_DATE, baseDue), with(TITLE, "Title"))

        task.applyRemote(remote = remote, local = base).let {
            assertEquals("Title", it.title) // proves the remote was merged
            assertEquals(start.allDay(), it.dueDate)
            assertEquals(pinnedStart, it.hideUntil) // the pre-merge start: noon, not start of day
        }
    }

    @Test
    fun appliedDueDateMoveReplacesNoonStartWithAllDayStart() {
        val start = DateTime(2027, 6, 10)
        val movedDue = start.plusDays(4)
        // cached base: a same-day DATE pair
        val base = newIcal(with(START_DATE, start), with(DUE_DATE, start))
        val task = newNoonPinnedTask(start)
        // remote: the start stays on its day, the due DATE moves days later
        val remote = newIcal(with(START_DATE, start), with(DUE_DATE, movedDue), with(TITLE, "Title"))

        task.applyRemote(remote = remote, local = base).let {
            assertEquals("Title", it.title) // proves the remote was merged
            assertEquals(movedDue.allDay(), it.dueDate)
            // the pin is cleared to the applied all-day start; a noon that no due equals
            // would be an orphaned state the app never produces on purpose
            assertEquals(start.startOfDay().millis, it.hideUntil)
        }
    }

    @Test
    fun appliedDueRemovalReplacesNoonStartWithAllDayStart() {
        val start = DateTime(2027, 6, 10)
        // cached base: a same-day DATE pair
        val base = newIcal(with(START_DATE, start), with(DUE_DATE, start))
        val task = newNoonPinnedTask(start)
        // remote: the start stays on its day, the due is removed
        val remote = newIcal(with(START_DATE, start), with(TITLE, "Title"))

        task.applyRemote(remote = remote, local = base).let {
            assertEquals("Title", it.title) // proves the remote was merged
            assertEquals(0L, it.dueDate) // the remote due removal still applies
            assertEquals(start.startOfDay().millis, it.hideUntil)
        }
    }

    @Test
    fun appliedSameDayTimedDueKeepsStartAtDueTime() {
        val start = DateTime(2027, 6, 10)
        val timedDue = start.withHourOfDay(15)
        // cached base: a same-day DATE pair
        val base = newIcal(with(START_DATE, start), with(DUE_DATE, start))
        val task = newNoonPinnedTask(start)
        // remote: the start stays on its day, the due becomes a timed DATE-TIME on that day
        val remote = newIcal(with(START_DATE, start), with(DUE_TIME, timedDue), with(TITLE, "Title"))

        task.applyRemote(remote = remote, local = base).let {
            assertEquals("Title", it.title) // proves the remote was merged
            assertEquals(timedDue.withSecondOfMinute(1).withMillisOfSecond(0).millis, it.dueDate)
            // still "Due time": the due gained a time on the day it was already on, and
            // the start follows it
            assertEquals(it.dueDate, it.hideUntil)
        }
    }

    @Test
    fun appliedLaterTimedDueReplacesNoonStartWithAllDayStart() {
        val start = DateTime(2027, 6, 10)
        val timedDue = start.plusDays(3).withHourOfDay(15)
        // cached base: a same-day DATE pair
        val base = newIcal(with(START_DATE, start), with(DUE_DATE, start))
        val task = newNoonPinnedTask(start)
        // remote: the start stays on its day, the due becomes a timed DATE-TIME days later
        val remote = newIcal(with(START_DATE, start), with(DUE_TIME, timedDue), with(TITLE, "Title"))

        task.applyRemote(remote = remote, local = base).let {
            assertEquals("Title", it.title) // proves the remote was merged
            assertEquals(timedDue.withSecondOfMinute(1).withMillisOfSecond(0).millis, it.dueDate)
            assertEquals(start.startOfDay().millis, it.hideUntil)
        }
    }

    @Test
    fun rejectedDueWithMatchingDatePairKeepsLocalNoonStart() {
        val start = DateTime(2027, 6, 10)
        val cachedDue = start.plusDays(2)
        // cached base: an independent DATE start D and a later DATE due
        val base = newIcal(with(START_DATE, start), with(DUE_DATE, cachedDue))
        // local: the due was moved onto the start and "Due time" picked, not yet pushed
        val task = newNoonPinnedTask(start)
        val pinnedStart = task.hideUntil
        // remote: a matching DATE pair on the start's day; the pair cannot apply because
        // the local due edit is pending, so the rejected due keeps the noon start
        val remote = newIcal(with(START_DATE, start), with(DUE_DATE, start), with(TITLE, "Title"))

        task.applyRemote(remote = remote, local = base).let {
            assertEquals("Title", it.title) // proves the remote was merged
            assertEquals(start.allDay(), it.dueDate)
            assertEquals(pinnedStart, it.hideUntil) // noon, not the floored start of day
        }
    }

    @Test
    fun followUpStartMoveAppliesAfterAppliedDueMove() {
        val start = DateTime(2027, 6, 10)
        val movedDue = start.plusDays(4)
        val base = newIcal(with(START_DATE, start), with(DUE_DATE, start))
        val task = newNoonPinnedTask(start)
        // first sync: the remote moves the due, clearing the pin to the all-day start
        task.applyRemote(
            remote = newIcal(with(START_DATE, start), with(DUE_DATE, movedDue)),
            local = base,
        )
        val movedStart = start.plusDays(2)
        // second sync: a later remote moves the start; the cache matches the merged state
        val nextBase = newIcal(with(START_DATE, start), with(DUE_DATE, movedDue))
        task.applyRemote(
            remote = newIcal(with(START_DATE, movedStart), with(DUE_DATE, movedDue), with(TITLE, "Title")),
            local = nextBase,
        ).let {
            assertEquals("Title", it.title) // proves the remote start edit was merged
            assertEquals(movedDue.allDay(), it.dueDate)
            assertEquals(movedStart.startOfDay().millis, it.hideUntil)
        }
    }

    @Test
    fun appliedDueDateMoveWithoutCachedTodoImportsAllDayStart() {
        val start = DateTime(2027, 6, 10)
        val movedDue = start.plusDays(4)
        val remote = newIcal(with(START_DATE, start), with(DUE_DATE, movedDue), with(TITLE, "Title"))

        // no cached VTODO (OpenTasks)
        newNoonPinnedTask(start)
            .applyRemote(remote = remote, local = null)
            .let {
                assertEquals("Title", it.title)
                assertEquals(movedDue.allDay(), it.dueDate)
                assertEquals(start.startOfDay().millis, it.hideUntil)
            }
    }

    @Test
    fun statelessSameDayTimedDueImportsAllDayStartOnEveryPull() {
        val start = DateTime(2027, 6, 10)
        val timedDue = start.withHourOfDay(15)
        val remote = newIcal(with(START_DATE, start), with(DUE_TIME, timedDue), with(TITLE, "Title"))
        val task = newNoonPinnedTask(start)

        // no cached VTODO (OpenTasks): every pull takes the literal import
        val first = task.applyRemote(remote = remote, local = null)
        assertEquals("Title", first.title)
        assertEquals(timedDue.withSecondOfMinute(1).withMillisOfSecond(0).millis, first.dueDate)
        assertEquals(start.startOfDay().millis, first.hideUntil)
        val firstDue = first.dueDate
        val firstStart = first.hideUntil
        task.applyRemote(remote = remote, local = null).let {
            assertEquals(timedDue.withSecondOfMinute(1).withMillisOfSecond(0).millis, it.dueDate)
            assertEquals(firstDue, it.dueDate) // the second application equals the first
            assertEquals(start.startOfDay().millis, it.hideUntil)
            assertEquals(firstStart, it.hideUntil)
        }
    }

    @Test
    fun equalDatePairIntoNewTaskImportsStartAtMidnight() {
        val due = newDateTime()

        newTask()
            .applyRemote(
                remote = newIcal(with(DUE_DATE, due), with(START_DATE, due)),
                local = null
            )
            .let {
                assertEquals(due.allDay(), it.dueDate)
                assertEquals(due.startOfDay().millis, it.hideUntil)
                assertNotEquals(it.dueDate, it.hideUntil)
            }
    }

    @Test
    fun midnightStartWithSameDayDueStaysAtMidnight() {
        val due = newDateTime()
        val pair = newIcal(with(DUE_DATE, due), with(START_DATE, due))

        // existing row: unmarked start at the start of its day, due on the same day
        newTask(with(TaskMaker.DUE_DATE, due), with(TaskMaker.START_DATE, due))
            .applyRemote(remote = pair, local = pair)
            .let {
                assertEquals(due.allDay(), it.dueDate)
                assertEquals(due.startOfDay().millis, it.hideUntil)
                assertNotEquals(it.dueDate, it.hideUntil) // no pin is acquired
            }
    }

    @Test
    fun statelessTimedStartWithSameDayDueImportsAllDayStart() {
        val day = DateTime(2027, 6, 10)
        // the start equals its timed due (seconds > 0): a "Due time" start, but not at an
        // unmarked local noon, so it is not the noon-pinned start that applyDates tracks
        val task = newTask(with(TaskMaker.DUE_TIME, day.withHourOfDay(15)))
            .apply { hideUntil = dueDate }
        val remote = newIcal(with(DUE_DATE, day), with(START_DATE, day), with(TITLE, "Title"))

        // no cached VTODO (OpenTasks): the DATE pair takes the literal import
        task.applyRemote(remote = remote, local = null).let {
            assertEquals("Title", it.title) // proves the remote was merged
            assertEquals(day.allDay(), it.dueDate)
            assertEquals(day.startOfDay().millis, it.hideUntil)
            assertNotEquals(it.dueDate, it.hideUntil) // no pin is acquired
        }
    }

    @Test
    fun remoteStartTimeAppliesToNoonPinnedTask() {
        val due = newDateTime()
        val start = due.startOfDay().withHourOfDay(9)
        val remote = newIcal(with(DUE_DATE, due), with(START_TIME, start))

        // cached VTODO (CalDAV)
        newNoonPinnedTask(due)
            .applyRemote(remote = remote, local = newIcal(with(DUE_DATE, due), with(START_DATE, due)))
            .let {
                assertEquals(due.allDay(), it.dueDate)
                assertEquals(start.plusSeconds(1).millis, it.hideUntil)
                assertNotEquals(it.dueDate, it.hideUntil)
            }

        // no cached VTODO (OpenTasks)
        newNoonPinnedTask(due)
            .applyRemote(remote = remote, local = null)
            .let {
                assertEquals(due.allDay(), it.dueDate)
                assertEquals(start.plusSeconds(1).millis, it.hideUntil)
                assertNotEquals(it.dueDate, it.hideUntil)
            }
    }

    @Test
    fun remoteAddsCreationDate() {
        val created = newDateTime()
        newTask(with(CREATION_TIME, created.minusMinutes(1)))
            .applyRemote(
                remote = newIcal(with(CREATED_AT, created.toUTC())),
                local = null
            )
            .let {
                assertEquals(created.millis, it.creationDate)
            }
    }

    @Test
    fun remoteUpdatesCreatedDespiteSubSecondLocalPrecision() {
        val lastSync = newDateTime().minusMinutes(10).startOfSecond()
        val localCreated = lastSync.withMillisOfSecond(907)
        val remoteCreated = newDateTime().minusMinutes(5)
        newTask(with(CREATION_TIME, localCreated))
            .applyRemote(
                remote = newIcal(with(CREATED_AT, remoteCreated.toUTC())),
                local = newIcal(with(CREATED_AT, lastSync.toUTC())),
            )
            .let {
                assertEquals(remoteCreated.millis, it.creationDate)
            }
    }

    @Test
    fun remoteAddsModified() {
        val modified = newDateTime().minusMinutes(5)
        newTask()
            .applyRemote(
                remote = newIcal(with(LAST_MODIFIED, modified.toUTC())),
                local = null
            )
            .let {
                assertEquals(modified.millis, it.modificationDate)
            }
    }

    @Test
    fun remoteUpdatesModified() {
        val modified = newDateTime().minusMinutes(10)
        val updated = newDateTime().minusMinutes(5)
        newTask(with(TaskMaker.MODIFICATION_TIME, modified))
            .applyRemote(
                remote = newIcal(with(LAST_MODIFIED, updated.toUTC())),
                local = newIcal(with(LAST_MODIFIED, modified.toUTC()))
            )
            .let {
                assertEquals(updated.millis, it.modificationDate)
            }
    }

    @Test
    fun localBeatsRemoteModified() {
        val modified = newDateTime().minusMinutes(10)
        val localEdit = newDateTime().minusMinutes(3)
        val remoteUpdate = newDateTime().minusMinutes(5)
        newTask(with(TaskMaker.MODIFICATION_TIME, localEdit))
            .applyRemote(
                remote = newIcal(with(LAST_MODIFIED, remoteUpdate.toUTC())),
                local = newIcal(with(LAST_MODIFIED, modified.toUTC()))
            )
            .let {
                assertEquals(localEdit.millis, it.modificationDate)
            }
    }

    @Test
    fun remoteUpdatesModifiedDespiteSubSecondLocalPrecision() {
        val lastSync = newDateTime().minusMinutes(10).startOfSecond()
        val localModDate = lastSync.withMillisOfSecond(907)
        val remoteUpdate = newDateTime().minusMinutes(5)
        newTask(with(TaskMaker.MODIFICATION_TIME, localModDate))
            .applyRemote(
                remote = newIcal(with(LAST_MODIFIED, remoteUpdate.toUTC())),
                local = newIcal(with(LAST_MODIFIED, lastSync.toUTC())),
            )
            .let {
                assertEquals(remoteUpdate.millis, it.modificationDate)
            }
    }

    @Test
    fun remoteModifiedClampedToNow() {
        val future = newDateTime().plusDays(1)
        newTask()
            .applyRemote(
                remote = newIcal(with(LAST_MODIFIED, future.toUTC())),
                local = null
            )
            .let {
                assertTrue(it.modificationDate <= org.tasks.time.DateTimeUtils2.currentTimeMillis())
            }
    }

    @Test
    fun remoteNullModifiedPreservesLocal() {
        val modified = newDateTime()
        newTask(with(TaskMaker.MODIFICATION_TIME, modified))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(with(LAST_MODIFIED, modified.toUTC()))
            )
            .let {
                assertEquals(modified.millis, it.modificationDate)
            }
    }

    @Test
    fun missingLastModifiedFallsBackToCreated() {
        val created = newDateTime().minusMinutes(5)
        newTask()
            .applyRemote(
                remote = newIcal(with(CREATED_AT, created.toUTC())),
                local = null
            )
            .let {
                assertEquals(created.millis, it.modificationDate)
            }
    }

    @Test
    fun lastModifiedBeatsCreated() {
        val created = newDateTime().minusMinutes(10)
        val modified = newDateTime().minusMinutes(5)
        newTask()
            .applyRemote(
                remote = newIcal(
                    with(CREATED_AT, created.toUTC()),
                    with(LAST_MODIFIED, modified.toUTC()),
                ),
                local = null
            )
            .let {
                assertEquals(modified.millis, it.modificationDate)
            }
    }

    @Test
    fun missingLastModifiedAndCreatedFallsBackToCurrentTime() {
        val before = org.tasks.time.DateTimeUtils2.currentTimeMillis()
        newTask()
            .applyRemote(
                remote = newIcal(),
                local = null
            )
            .let {
                assertTrue(it.modificationDate >= before)
                assertTrue(it.modificationDate <= org.tasks.time.DateTimeUtils2.currentTimeMillis())
            }
    }

    @Test
    fun dtStampSetsModifiedWhenLastModifiedAndCreatedMissing() {
        val dtStamp = newDateTime().minusDays(3)
        newTask()
            .applyRemote(
                remote = newIcal(with(DT_STAMP, dtStamp.toUTC())),
                local = null
            )
            .let {
                assertEquals(dtStamp.millis, it.modificationDate)
            }
    }

    @Test
    fun dtStampSetsCreationWhenCreatedMissing() {
        val dtStamp = newDateTime().minusDays(3)
        newTask()
            .applyRemote(
                remote = newIcal(with(DT_STAMP, dtStamp.toUTC())),
                local = null
            )
            .let {
                assertEquals(dtStamp.millis, it.creationDate)
            }
    }

    @Test
    fun lastModifiedBeatsDtStamp() {
        val dtStamp = newDateTime().minusMinutes(1)
        val modified = newDateTime().minusMinutes(5)
        newTask()
            .applyRemote(
                remote = newIcal(
                    with(LAST_MODIFIED, modified.toUTC()),
                    with(DT_STAMP, dtStamp.toUTC()),
                ),
                local = null
            )
            .let {
                assertEquals(modified.millis, it.modificationDate)
            }
    }

    @Test
    fun createdBeatsDtStampForCreation() {
        val dtStamp = newDateTime().minusMinutes(1)
        val created = newDateTime().minusDays(10)
        newTask()
            .applyRemote(
                remote = newIcal(
                    with(CREATED_AT, created.toUTC()),
                    with(DT_STAMP, dtStamp.toUTC()),
                ),
                local = null
            )
            .let {
                assertEquals(created.millis, it.creationDate)
            }
    }

    @Test
    fun creationImmutableWhenDtStampAdvances() {
        val imported = newDateTime().minusDays(30)
        val serverEdit = newDateTime().minusDays(3)
        val task = newTask()
            .applyRemote(
                remote = newIcal(with(DT_STAMP, imported.toUTC())),
                local = null
            )
        assertEquals(imported.millis, task.creationDate)
        assertEquals(imported.millis, task.modificationDate)
        task
            .applyRemote(
                remote = newIcal(with(DT_STAMP, serverEdit.toUTC())),
                local = newIcal(with(DT_STAMP, imported.toUTC()))
            )
            .let {
                assertEquals(imported.millis, it.creationDate)
                assertEquals(serverEdit.millis, it.modificationDate)
            }
    }

    @Test
    fun remoteSetsRecurrence() =
        newTask()
            .applyRemote(
                remote = newIcal(with(RRULE, "FREQ=DAILY")),
                local = null
            )
            .let {
                assertEquals("FREQ=DAILY", it.recurrence)
            }

    @Test
    fun remoteUpdatesRecurrence() =
        newTask(with(TaskMaker.RECUR, "FREQ=DAILY"))
            .applyRemote(
                remote = newIcal(with(RRULE, "FREQ=MONTHLY")),
                local = newIcal(with(RRULE, "FREQ=DAILY"))
            )
            .let {
                assertEquals("FREQ=MONTHLY", it.recurrence)
            }

    @Test
    fun remoteRemovesRecurrence() =
        newTask(with(TaskMaker.RECUR, "FREQ=DAILY"))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(with(RRULE, "FREQ=DAILY"))
            )
            .let {
                assertNull(it.recurrence)
            }

    @Test
    fun localRemovesRecurrence() =
        newTask()
            .applyRemote(
                remote = newIcal(with(RRULE, "FREQ=DAILY")),
                local = newIcal(with(RRULE, "FREQ=DAILY"))
            )
            .let {
                assertNull(it.recurrence)
            }

    @Test
    fun localBeatsRemoteRecurrence() =
        newTask(with(TaskMaker.RECUR, "FREQ=WEEKLY"))
            .applyRemote(
                remote = newIcal(with(RRULE, "FREQ=MONTHLY")),
                local = newIcal(with(RRULE, "FREQ=DAILY"))
            )
            .let {
                assertEquals("FREQ=WEEKLY", it.recurrence)
            }

    @Test
    fun remoteSetsCompletedStatus() =
        newTask()
            .applyRemote(
                remote = newIcal(with(STATUS, TodoStatus.COMPLETED)),
                local = null
            )
            .let {
                assertTrue(it.isCompleted)
            }

    @Test
    fun remoteUpdatesCompletedStatus() =
        newTask()
            .applyRemote(
                remote = newIcal(with(STATUS, TodoStatus.COMPLETED)),
                local = newIcal(with(STATUS, TodoStatus.IN_PROCESS))
            )
            .let {
                assertTrue(it.isCompleted)
            }

    @Test
    fun remoteRemovesCompletedStatus() {
        val now = newDateTime()
        newTask(with(COMPLETION_TIME, now))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(
                    with(STATUS, TodoStatus.COMPLETED),
                    with(COMPLETED_AT, now)
                )
            )
            .let {
                assertFalse(it.isCompleted)
            }
    }

    @Test
    fun remoteSetsCompletedAt() {
        val now = newDateTime()
        newTask()
            .applyRemote(
                remote = newIcal(with(COMPLETED_AT, now.toUTC())),
                local = null
            )
            .let {
                assertEquals(now.startOfSecond().millis, it.completionDate)
            }
    }

    @Test
    fun remoteUpdatesCompletedAt() {
        val now = newDateTime()
        newTask(with(COMPLETION_TIME, now))
            .applyRemote(
                remote = newIcal(with(COMPLETED_AT, now.plusMinutes(5).toUTC())),
                local = newIcal(
                    with(COMPLETED_AT, now.toUTC()),
                    with(STATUS, TodoStatus.COMPLETED)
                )
            )
            .let {
                assertEquals(now.plusMinutes(5).startOfSecond().millis, it.completionDate)
            }
    }

    @Test
    fun remoteRemovesCompletedAt() {
        val now = newDateTime()
        newTask(with(COMPLETION_TIME, now))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(
                    with(COMPLETED_AT, now.toUTC()),
                    with(STATUS, TodoStatus.COMPLETED)
                )
            )
            .let {
                assertFalse(it.isCompleted)
            }
    }

    @Test
    fun localRemovesCompletedAt() {
        val now = newDateTime()
        newTask()
            .applyRemote(
                remote = newIcal(with(COMPLETED_AT, now.toUTC())),
                local = newIcal(
                    with(COMPLETED_AT, now.toUTC()),
                    with(STATUS, TodoStatus.COMPLETED)
                )
            )
            .let {
                assertFalse(it.isCompleted)
            }
    }

    @Test
    fun localBeatsRemoteCompletedAt() {
        val now = newDateTime()
        newTask(with(COMPLETION_TIME, now.plusMinutes(2)))
            .applyRemote(
                remote = newIcal(with(COMPLETED_AT, now.plusMinutes(1).toUTC())),
                local = newIcal(
                    with(COMPLETED_AT, now.toUTC()),
                    with(STATUS, TodoStatus.COMPLETED)
                )
            )
            .let {
                assertEquals(now.plusMinutes(2).millis, it.completionDate)
            }
    }

    @Test
    fun remoteSetsCollapsed() {
        newTask()
            .applyRemote(
                remote = newIcal(with(COLLAPSED, true)),
                local = null
            )
            .let {
                assertTrue(it.isCollapsed)
            }
    }

    @Test
    fun remoteRemovesCollapsed() {
        newTask(with(TaskMaker.COLLAPSED, true))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(with(COLLAPSED, true))
            )
            .let {
                assertFalse(it.isCollapsed)
            }
    }

    @Test
    fun localBeatsRemoteCollapsed() {
        newTask(with(TaskMaker.COLLAPSED, true))
            .applyRemote(
                remote = newIcal(with(COLLAPSED, false)),
                local = newIcal(with(COLLAPSED, false))
            )
            .let {
                assertTrue(it.isCollapsed)
            }
    }

    @Test
    fun remoteSetsOrder() =
        newTask()
            .applyRemote(
                remote = newIcal(with(iCalMaker.ORDER, 1234)),
                local = null
            )
            .let {
                assertEquals(1234L, it.order)
            }

    @Test
    fun remoteRemovesOrder() =
        newTask(with(TaskMaker.ORDER, 1234))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(with(iCalMaker.ORDER, 1234))
            )
            .let {
                assertNull(it.order)
            }

    @Test
    fun localRemovesOrder() =
        newTask()
            .applyRemote(
                remote = newIcal(with(iCalMaker.ORDER, 1234)),
                local = newIcal(with(iCalMaker.ORDER, 1234))
            )
            .let {
                assertNull(it.order)
            }

    @Test
    fun localBeatsRemoteOrder() =
        newTask(with(TaskMaker.ORDER, 789L))
            .applyRemote(
                remote = newIcal(with(iCalMaker.ORDER, 456L)),
                local = newIcal(with(iCalMaker.ORDER, 123))
            )
            .let {
                assertEquals(789L, it.order)
            }

    @Test
    fun remoteSetsParent() =
        newCaldavTask()
            .applyRemote(
                remote = newIcal(with(PARENT, "1234")),
                local = null
            )
            .let {
                assertEquals("1234", it.remoteParent)
            }

    @Test
    fun remoteRemovesParent() =
        newCaldavTask(with(REMOTE_PARENT, "1234"))
            .applyRemote(
                remote = newIcal(),
                local = newIcal(with(PARENT, "1234"))
            )
            .let {
                assertNull(it.remoteParent)
            }

    @Test
    fun localRemovesParent() =
        newCaldavTask()
            .applyRemote(
                remote = newIcal(with(PARENT, "1234")),
                local = newIcal(with(PARENT, "1234"))
            )
            .let {
                assertNull(it.remoteParent)
            }

    @Test
    fun localBeatsRemoteParent() =
        newCaldavTask(with(REMOTE_PARENT, "789"))
            .applyRemote(
                remote = newIcal(with(PARENT, "456")),
                local = newIcal(with(PARENT, "123"))
            )
            .let {
                assertEquals("789", it.remoteParent)
            }

    companion object {
        private fun DateTime.allDay() =
            createDueDate(URGENCY_SPECIFIC_DAY, millis)

        // all-day due with a "Due time" start: unmarked local noon, hideUntil == dueDate
        private fun newNoonPinnedTask(due: DateTime) =
            newTask(with(TaskMaker.DUE_DATE, due)).apply { hideUntil = dueDate }

        private fun org.tasks.data.entity.Task.assertNoonPin(due: Long) {
            assertEquals(due, dueDate)
            assertEquals(dueDate, hideUntil)
        }
    }
}