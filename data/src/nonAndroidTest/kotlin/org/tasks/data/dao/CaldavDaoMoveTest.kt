package org.tasks.data.dao

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.runBlocking
import org.tasks.data.TaskContainer
import org.tasks.data.db.Database
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_CALDAV
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Task
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class CaldavDaoMoveTest {
    private lateinit var db: Database
    private lateinit var taskDao: TaskDao
    private lateinit var caldavDao: CaldavDao

    @BeforeTest
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder<Database>()
            .setDriver(BundledSQLiteDriver())
            .addCallback(Database.CALLBACK)
            .build()
        taskDao = db.taskDao()
        caldavDao = db.caldavDao()
        caldavDao.insert(CaldavAccount(uuid = ACCOUNT, accountType = TYPE_CALDAV))
        caldavDao.insert(CaldavCalendar(uuid = CALENDAR, account = ACCOUNT))
        caldavDao.insert(CaldavCalendar(uuid = OTHER, account = ACCOUNT))
    }

    @AfterTest
    fun tearDown() {
        db.close()
    }

    private suspend fun add(
        title: String,
        order: Long? = null,
        parent: Long = 0,
        calendar: String = CALENDAR,
        deleted: Boolean = false,
    ): Long {
        val task = Task(title = title, parent = parent, order = order, creationDate = CREATED, deletionDate = if (deleted) 1L else 0L)
        taskDao.createNew(task)
        caldavDao.insert(CaldavTask(task = task.id, calendar = calendar))
        return task.id
    }

    private suspend fun container(id: Long) =
        TaskContainer(task = taskDao.fetch(id)!!, caldavTask = caldavDao.getTask(id))

    private suspend fun titles(parent: Long = 0) =
        caldavDao.getSiblings(CALENDAR, parent).map { it.task.title }

    private suspend fun orders(parent: Long = 0) =
        caldavDao.getSiblings(CALENDAR, parent).map { it.task.order }

    private suspend fun dirtyVersions(): Map<Long, Any?> {
        val ids = caldavDao.getSiblings(CALENDAR, 0).map { it.id }
        return db.dirtyDao().getDirtyStateByTaskIds(ids)
    }

    private suspend fun changedSince(before: Map<Long, Any?>): List<Long> {
        val after = dirtyVersions()
        return after.keys.filter { after[it] != before[it] }.sorted()
    }

    @Test
    fun droppingBetweenTiedSiblingsLandsBetweenThem() = runBlocking {
        val ids = listOf("01", "02", "03", "04").map { add(it) }

        caldavDao.move(container(ids[3]), newParent = 0, after = ids[0])

        assertEquals(listOf("01", "04", "02", "03"), titles())
    }

    @Test
    fun movedTaskDoesNotSnapBackToItsTitlePosition() = runBlocking {
        val ids = listOf("01", "02", "03", "04").map { add(it) }

        caldavDao.move(container(ids[0]), newParent = 0, after = ids[2])

        assertEquals(listOf("02", "03", "01", "04"), titles())
    }

    @Test
    fun droppingBeforeFirstMovesToTop() = runBlocking {
        val ids = listOf("01", "02", "03").map { add(it) }

        caldavDao.move(container(ids[2]), newParent = 0, before = ids[0])

        assertEquals(listOf("03", "01", "02"), titles())
    }

    @Test
    fun tiesAreResolvedToDistinctOrders() = runBlocking {
        val ids = listOf("01", "02", "03", "04").map { add(it) }

        caldavDao.move(container(ids[3]), newParent = 0, after = ids[1])

        val orders = orders()
        assertEquals(orders.distinct(), orders)
        assertEquals(orders.sortedBy { it }, orders)
    }

    @Test
    fun gapIsUsedWithoutTouchingSiblings() = runBlocking {
        val a = add("a", order = 0)
        val b = add("b", order = 100)
        val c = add("c", order = 200)

        val before = dirtyVersions()

        caldavDao.move(container(c), newParent = 0, after = a)

        assertEquals(listOf("a", "c", "b"), titles())
        assertEquals(listOf<Long?>(0, 50, 100), orders())
        assertEquals(listOf(c), changedSince(before))
    }

    @Test
    fun subtasksAreOrderedWithinTheirParent() = runBlocking {
        val parent = add("parent")
        val ids = listOf("01", "02", "03").map { add(it, parent = parent) }
        add("top level", order = 0)

        caldavDao.move(container(ids[2]), newParent = parent, after = ids[0])

        assertEquals(listOf("01", "03", "02"), titles(parent))
    }

    @Test
    fun droppingInPlaceChangesNothing() = runBlocking {
        val a = add("a", order = 0)
        val b = add("b", order = 100)

        val before = dirtyVersions()

        assertFalse(caldavDao.move(container(b), newParent = 0, after = a))
        assertEquals(emptyList(), changedSince(before))
    }

    @Test
    fun shiftedSiblingsAreMarkedDirty() = runBlocking {
        val a = add("a", order = 0)
        val b = add("b", order = 1)
        val c = add("c", order = 2)
        val before = dirtyVersions()

        caldavDao.move(container(c), newParent = 0, after = a)

        assertEquals(listOf("a", "c", "b"), titles())
        assertEquals(listOf(b, c), changedSince(before))
    }

    @Test
    fun tasksInOtherCalendarsAreLeftAlone() = runBlocking {
        val a = add("a", order = 0)
        val b = add("b", order = 1)
        val elsewhere = add("elsewhere", order = 1, calendar = OTHER)

        caldavDao.move(container(b), newParent = 0, before = a)

        assertEquals(1L, taskDao.fetch(elsewhere)!!.order)
    }

    @Test
    fun deletedTasksAreIgnored() = runBlocking {
        val a = add("a", order = 0)
        val gone = add("gone", order = 1, deleted = true)
        val c = add("c", order = 2)

        caldavDao.move(container(c), newParent = 0, after = a)

        assertEquals(1L, taskDao.fetch(gone)!!.order)
        assertEquals(listOf("a", "c"), titles())
    }

    @Test
    fun movingUpOnlyShiftsTasksBetweenNewAndOldPosition() = runBlocking {
        val ids = (0L..4L).map { add("$it", order = it) }

        caldavDao.move(container(ids[3]), newParent = 0, before = ids[1])

        assertEquals(listOf("0", "3", "1", "2", "4"), titles())
        assertEquals(listOf<Long?>(0, 1, 2, 3, 4), orders())
    }

    @Test
    fun bumpingStopsAtTheFirstGap() = runBlocking {
        val a = add("a", order = 0)
        val b = add("b", order = 1)
        val c = add("c", order = 3)
        val d = add("d", order = 4)

        caldavDao.move(container(d), newParent = 0, after = a)

        assertEquals(listOf("a", "d", "b", "c"), titles())
        assertEquals(listOf<Long?>(0, 1, 2, 3), orders())
    }

    @Test
    fun tasksMovedToAnotherListAreIgnored() = runBlocking {
        val a = add("a", order = 0)
        val moved = add("moved", order = 1)
        caldavDao.update(caldavDao.getTask(moved)!!.copy(deleted = 1L))
        val c = add("c", order = 2)

        caldavDao.move(container(c), newParent = 0, after = a)

        assertEquals(1L, taskDao.fetch(moved)!!.order)
        assertEquals(listOf("a", "c"), titles())
    }

    companion object {
        private const val ACCOUNT = "account"
        private const val CALENDAR = "calendar"
        private const val OTHER = "other"
        private const val CREATED = 1797181257000L
    }
}
