package org.tasks.opentasks

import at.bitfire.ical4android.Task as Ical4androidTask
import com.natpryce.makeiteasy.MakeItEasy.with
import org.tasks.data.entity.Task
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import org.dmfs.tasks.contract.TaskContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.tasks.TestUtilities.withTZ
import org.tasks.caldav.toVTodo
import org.tasks.data.entity.CaldavCalendar
import org.tasks.makers.CaldavTaskMaker
import org.tasks.makers.CaldavTaskMaker.newCaldavTask
import org.tasks.makers.TaskMaker
import org.tasks.makers.TaskMaker.newTask
import org.tasks.icalendar.ICalDate
import org.tasks.time.DateTime
import java.io.StringReader

@HiltAndroidTest
class OpenTasksDueDateTests : OpenTasksTest() {

    @Test
    fun readDueDatePositiveOffset() = runBlocking {
        val (_, list) = withVtodo(ALL_DAY_DUE)

        withTZ(BERLIN.id) {
            synchronizer.sync(hasPro = true)
        }

        val caldavTask = caldavDao.getTaskByRemoteId(list.uuid!!, "3863299529704302692")
        val task = taskDao.fetch(caldavTask!!.task)
        assertEquals(
                DateTime(2021, 2, 1, 12, 0, 0, 0, BERLIN).millis,
                task?.dueDate
        )
    }

    @Test
    fun writeDueDatePositiveOffset() = withTZ(BERLIN.id) {
        val (listId, list) = openTaskDao.insertList()
        val taskId = taskDao.createNew(newTask(
                with(TaskMaker.DUE_DATE, DateTime(2021, 2, 1))
        ))
        caldavDao.insert(newCaldavTask(
                with(CaldavTaskMaker.CALENDAR, list.uuid),
                with(CaldavTaskMaker.REMOTE_ID, "1234"),
                with(CaldavTaskMaker.TASK, taskId)
        ))

        synchronizer.sync(hasPro = true)

        assertEquals(
                1612137600000,
                openTaskDao.getTask(listId, "1234")?.task?.due?.date?.time
        )
    }

    @Test
    fun readDueDateNoOffset() = runBlocking {
        val (_, list) = withVtodo(ALL_DAY_DUE)

        withTZ(LONDON.id) {
            synchronizer.sync(hasPro = true)
        }

        val caldavTask = caldavDao.getTaskByRemoteId(list.uuid!!, "3863299529704302692")
        val task = taskDao.fetch(caldavTask!!.task)
        assertEquals(
                DateTime(2021, 2, 1, 12, 0, 0, 0, LONDON).millis,
                task?.dueDate
        )
    }

    @Test
    fun writeDueDateNoOffset() = withTZ(LONDON.id) {
        val (listId, list) = openTaskDao.insertList()
        val taskId = taskDao.createNew(newTask(
                with(TaskMaker.DUE_DATE, DateTime(2021, 2, 1))
        ))
        caldavDao.insert(newCaldavTask(
                with(CaldavTaskMaker.CALENDAR, list.uuid),
                with(CaldavTaskMaker.REMOTE_ID, "1234"),
                with(CaldavTaskMaker.TASK, taskId)
        ))

        synchronizer.sync(hasPro = true)

        assertEquals(
                1612137600000,
                openTaskDao.getTask(listId, "1234")?.task?.due?.date?.time
        )
    }

    @Test
    fun readDueDateNegativeOffset() = runBlocking {
        val (_, list) = withVtodo(ALL_DAY_DUE)

        withTZ(NEW_YORK.id) {
            synchronizer.sync(hasPro = true)
        }

        val caldavTask = caldavDao.getTaskByRemoteId(list.uuid!!, "3863299529704302692")
        val task = taskDao.fetch(caldavTask!!.task)
        assertEquals(
                DateTime(2021, 2, 1, 12, 0, 0, 0, NEW_YORK).millis,
                task?.dueDate
        )
    }

    @Test
    fun writeDueDateNegativeOffset() = withTZ(NEW_YORK.id) {
        val (listId, list) = openTaskDao.insertList()
        val taskId = taskDao.createNew(newTask(
                with(TaskMaker.DUE_DATE, DateTime(2021, 2, 1))
        ))
        caldavDao.insert(newCaldavTask(
                with(CaldavTaskMaker.CALENDAR, list.uuid),
                with(CaldavTaskMaker.REMOTE_ID, "1234"),
                with(CaldavTaskMaker.TASK, taskId)
        ))

        synchronizer.sync(hasPro = true)

        assertEquals(
                1612137600000,
                openTaskDao.getTask(listId, "1234")?.task?.due?.date?.time
        )
    }

    @Test
    fun pushStartTimeBeforeDueTime() = withTZ(CHICAGO.id) {
        val (listId, list) = openTaskDao.insertList()
        val task = newTask(
                with(TaskMaker.HIDE_TYPE, Task.HIDE_UNTIL_DUE_TIME),
                with(TaskMaker.DUE_TIME, DateTime(2021, 2, 1, 16, 0))
        )
        taskDao.createNew(task)
        caldavDao.insert(newCaldavTask(
                with(CaldavTaskMaker.CALENDAR, list.uuid),
                with(CaldavTaskMaker.REMOTE_ID, "1234"),
                with(CaldavTaskMaker.TASK, task.id)
        ))

        synchronizer.sync(hasPro = true)

        assertEquals(
                1612216800000,
                openTaskDao.getTask(listId, "1234")?.task?.dtStart?.date?.time
        )
        assertEquals(
                1612216801000,
                openTaskDao.getTask(listId, "1234")?.task?.due?.date?.time
        )
    }

    @Test
    fun startTimeEqualDueTime() = runBlocking {
        val (_, list) = withVtodo(START_TIME_DUE_TIME)

        withTZ(CHICAGO.id) {
            synchronizer.sync(hasPro = true)
        }

        val caldavTask = caldavDao.getTaskByRemoteId(list.uuid!!, "2009955511573185442")
        val task = taskDao.fetch(caldavTask!!.task)!!
        assertEquals(DateTime(2021, 2, 4, 8, 0, 1, 0, CHICAGO).millis, task.dueDate)
        assertEquals(task.dueDate, task.hideUntil)
    }

    @Test
    fun startTimeEqualDueTimeNoOffset() = runBlocking {
        val (_, list) = withVtodo(START_TIME_DUE_TIME_NO_OFFSET)

        withTZ(CHICAGO.id) {
            synchronizer.sync(hasPro = true)
        }

        val caldavTask = caldavDao.getTaskByRemoteId(list.uuid!!, "2009955511573185442")
        val task = taskDao.fetch(caldavTask!!.task)!!
        assertEquals(DateTime(2021, 2, 4, 8, 0, 1, 0, CHICAGO).millis, task.dueDate)
        assertEquals(task.dueDate, task.hideUntil)
    }

    @Test
    fun dateEchoKeepsDueTimeStartAtNoon() = withTZ(CHICAGO.id) {
        val pushed = pushDueTimeStart()

        // the provider holds the row this app actually writes: DUE and DTSTART as DATE on the due day
        openTaskDao.getTask(pushed.listId, UID)!!.task!!.toVTodo().let {
            assertEquals("DUE", ICalDate.Date(2021, 2, 1), it.due)
            assertEquals("DTSTART", ICalDate.Date(2021, 2, 1), it.dtStart)
        }

        changeRemoteTask(pushed.listId, DATE_ECHO, REMOTE_ETAG)
        synchronizer.sync(hasPro = true)

        val pulled = taskDao.fetch(pushed.taskId)!!
        assertEquals("remote title", pulled.title) // proves the pull was processed
        assertEquals(DateTime(2021, 2, 1, 12, 0, 0, 0, CHICAGO).millis, pulled.dueDate)
        assertEquals(pulled.dueDate, pulled.hideUntil)

        // pull the same remote row a second time: forget the etag so the row is applied again
        caldavDao.update(caldavDao.getTaskByRemoteId(pushed.list.uuid!!, UID)!!.copy(etag = null))
        synchronizer.sync(hasPro = true)

        assertEquals(REMOTE_ETAG, caldavDao.getTaskByRemoteId(pushed.list.uuid!!, UID)!!.etag)
        assertEquals(pulled, taskDao.fetch(pushed.taskId))
    }

    @Test
    fun pairedDateMoveKeepsDueTimeStartAtNoon() = withTZ(CHICAGO.id) {
        val pushed = pushDueTimeStart()

        changeRemoteTask(pushed.listId, PAIRED_DATE_MOVE, REMOTE_ETAG)
        synchronizer.sync(hasPro = true)

        val task = taskDao.fetch(pushed.taskId)!!
        assertEquals("remote title", task.title) // proves the pull was processed
        assertEquals(DateTime(2021, 2, 8, 12, 0, 0, 0, CHICAGO).millis, task.dueDate)
        assertEquals(task.dueDate, task.hideUntil)
    }

    @Test
    fun remoteStartDateMoveAppliesToDueTimeStart() = withTZ(CHICAGO.id) {
        val pushed = pushDueTimeStart()

        changeRemoteTask(pushed.listId, START_DATE_MOVE, REMOTE_ETAG)
        synchronizer.sync(hasPro = true)

        val task = taskDao.fetch(pushed.taskId)!!
        assertEquals("remote title", task.title) // proves the pull was processed
        assertEquals(DateTime(2021, 2, 1, 12, 0, 0, 0, CHICAGO).millis, task.dueDate)
        // the DATE start imports at the start of its day; no pin is invented
        assertEquals(DateTime(2021, 1, 25, 0, 0, 0, 0, CHICAGO).millis, task.hideUntil)
        assertNotEquals(task.dueDate, task.hideUntil)
    }

    private data class PushedTask(val listId: Long, val list: CaldavCalendar, val taskId: Long)

    /** A local "Due time" start on an all-day due date, pushed to the provider by a real sync. */
    private suspend fun pushDueTimeStart(): PushedTask {
        val (listId, list) = openTaskDao.insertList()
        val task = newTask(
                with(TaskMaker.TITLE, "local title"),
                with(TaskMaker.DUE_DATE, DateTime(2021, 2, 1)),
                with(TaskMaker.HIDE_TYPE, Task.HIDE_UNTIL_DUE_TIME)
        )
        taskDao.createNew(task)
        caldavDao.insert(newCaldavTask(
                with(CaldavTaskMaker.CALENDAR, list.uuid),
                with(CaldavTaskMaker.REMOTE_ID, UID),
                with(CaldavTaskMaker.TASK, task.id)
        ))

        synchronizer.sync(hasPro = true)

        assertNotNull(openTaskDao.getTask(listId, UID))
        return PushedTask(listId, list, task.id)
    }

    /**
     * Rewrites the pushed provider row in place with what the remote holds now, the way a sync
     * adapter delivers a server change: same row, same uid, new etag.
     */
    private suspend fun changeRemoteTask(listId: Long, vtodo: String, etag: String) {
        val row = openTaskDao.getTask(listId, UID)!!
        row.task = Ical4androidTask.tasksFromReader(StringReader(vtodo)).first()
        openTaskDao.batch(listOf(row
                .toBuilder(openTaskDao.tasks.buildUpon()
                        .appendQueryParameter(TaskContract.CALLER_IS_SYNCADAPTER, "true")
                        .build())
                .withValue(TaskContract.Tasks.SYNC1, etag)
                .build()))
    }

    companion object {
        private const val UID = "1234"
        private const val REMOTE_ETAG = "remote-etag"

        private val BERLIN = TimeZone.of("Europe/Berlin")
        private val LONDON = TimeZone.of("Europe/London")
        private val NEW_YORK = TimeZone.of("America/New_York")
        private val CHICAGO = TimeZone.of("America/Chicago")

        private val ALL_DAY_DUE = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:+//IDN tasks.org//android-110304//EN
            BEGIN:VTODO
            DTSTAMP:20210129T155402Z
            UID:3863299529704302692
            CREATED:20210129T155318Z
            LAST-MODIFIED:20210129T155329Z
            SUMMARY:Due date
            DUE;VALUE=DATE:20210201
            END:VTODO
            END:VCALENDAR
        """.trimIndent()

        private val START_TIME_DUE_TIME = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:+//IDN tasks.org//android-110305//EN
            BEGIN:VTODO
            DTSTAMP:20210203T164753Z
            UID:2009955511573185442
            CREATED:20210203T164728Z
            LAST-MODIFIED:20210203T164750Z
            SUMMARY:Start time
            X-APPLE-SORT-ORDER:-5
            DUE;TZID=America/Chicago:20210204T080001
            DTSTART;TZID=America/Chicago:20210204T080000
            END:VTODO
            END:VCALENDAR
        """.trimIndent()

        private val START_TIME_DUE_TIME_NO_OFFSET = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:+//IDN tasks.org//android-110305//EN
            BEGIN:VTODO
            DTSTAMP:20210203T164753Z
            UID:2009955511573185442
            CREATED:20210203T164728Z
            LAST-MODIFIED:20210203T164750Z
            SUMMARY:Start time
            X-APPLE-SORT-ORDER:-5
            DUE;TZID=America/Chicago:20210204T080000
            DTSTART;TZID=America/Chicago:20210204T080000
            END:VTODO
            END:VCALENDAR
        """.trimIndent()

        private val DATE_ECHO = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:+//IDN tasks.org//android-110305//EN
            BEGIN:VTODO
            UID:$UID
            DTSTAMP:20210203T164753Z
            SUMMARY:remote title
            DUE;VALUE=DATE:20210201
            DTSTART;VALUE=DATE:20210201
            END:VTODO
            END:VCALENDAR
        """.trimIndent()

        private val PAIRED_DATE_MOVE = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:+//IDN tasks.org//android-110305//EN
            BEGIN:VTODO
            UID:$UID
            DTSTAMP:20210203T164753Z
            SUMMARY:remote title
            DUE;VALUE=DATE:20210208
            DTSTART;VALUE=DATE:20210208
            END:VTODO
            END:VCALENDAR
        """.trimIndent()

        private val START_DATE_MOVE = """
            BEGIN:VCALENDAR
            VERSION:2.0
            PRODID:+//IDN tasks.org//android-110305//EN
            BEGIN:VTODO
            UID:$UID
            DTSTAMP:20210203T164753Z
            SUMMARY:remote title
            DUE;VALUE=DATE:20210201
            DTSTART;VALUE=DATE:20210125
            END:VTODO
            END:VCALENDAR
        """.trimIndent()
    }
}