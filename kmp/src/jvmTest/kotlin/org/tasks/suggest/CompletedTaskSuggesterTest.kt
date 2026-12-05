package org.tasks.suggest

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock
import org.tasks.DatabaseTest
import org.tasks.InMemoryDataStore
import org.tasks.data.TaskSaver
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Task
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCompleter

/** The completed tasks read for suggestions, and putting one back on the list. */
class CompletedTaskSuggesterTest : DatabaseTest() {
    private val taskDao = db.taskDao()
    private val caldavDao = db.caldavDao()
    private val preferences = TasksPreferences(InMemoryDataStore())

    private val completer = TaskCompleter(
        taskDao = taskDao,
        taskSaver = TaskSaver(
            taskDao = taskDao,
            refreshBroadcaster = mock(),
            notifier = mock(),
            locationService = mock(),
            timerPlugin = mock(),
            backgroundWork = mock(),
            caldavDao = caldavDao,
        ),
        notifier = mock(),
        refreshBroadcaster = mock(),
        repeatTaskHelper = mock(),
        caldavDao = caldavDao,
        calendarHelper = mock(),
        completionDao = db.completionDao(),
        soundPlayer = mock(),
    )

    private val suggester = CompletedTaskSuggester(taskDao, completer, preferences)

    private suspend fun task(
        title: String,
        list: String = "shop",
        completedAt: Long = 0,
        parent: Long = 0,
        block: Task.() -> Unit = {},
    ): Task {
        val task = Task(title = title, completionDate = completedAt, parent = parent).apply(block)
        taskDao.createNew(task)
        caldavDao.insert(CaldavTask(task = task.id, calendar = list))
        return task
    }

    @Test
    fun candidatesAreTheListsCompletedTopLevelTasksNewestFirst() = runBlocking {
        val old = task("Milk", completedAt = 100)
        val recent = task("Bread", completedAt = 300)
        task("Cheese") // open
        task("Milk", list = "other", completedAt = 200)
        task("Wekelijks", completedAt = 200) { recurrence = "FREQ=WEEKLY" }
        task("Weg", completedAt = 200) { deletionDate = 1 }
        task("Sub", completedAt = 200, parent = old.id)
        task("Alleen lezen", completedAt = 200) { readOnly = true }

        assertEquals(listOf(recent.id, old.id), suggester.candidates("shop").map { it.id })
        assertEquals(listOf("Milk"), CompletedSuggestions.suggest("mil", suggester.candidates("shop")).map { it.title })
    }

    @Test
    fun switchedOffOrNoListGivesNothing() = runBlocking {
        task("Milk", completedAt = 100)
        assertTrue(suggester.enabled())
        assertEquals(emptyList<Task>(), suggester.candidates(null))
        suggester.setEnabled(false)
        assertEquals(emptyList<Task>(), suggester.candidates("shop"))
        suggester.setEnabled(true)
        assertEquals(1, suggester.candidates("shop").size)
    }

    @Test
    fun restoreUncompletesTheTaskAndCreatesNothing() = runBlocking {
        val milk = task("Milk", completedAt = 100) { notes = "semi-skimmed" }
        val before = taskDao.getAll().size

        val restored = suggester.restore(milk.id)

        assertFalse(restored!!.isCompleted)
        assertEquals("semi-skimmed", restored.notes)
        assertEquals(milk.uuid, restored.uuid)
        // one "Milk", not completed, no new task
        assertEquals(before, taskDao.getAll().size)
        val milks = taskDao.getAll().filter { it.title == "Milk" }
        assertEquals(1, milks.size)
        assertFalse(milks.single().isCompleted)
        // marked as changed, so sync sends it like any un-complete
        assertTrue(restored.modificationDate >= milk.modificationDate)
        // and it is no longer suggested
        assertEquals(emptyList<Task>(), suggester.candidates("shop"))
    }

    @Test
    fun restoreAlsoReopensWhatItsCompletionClosed() = runBlocking {
        val parent = task("Boodschappen")
        val child = task("Milk", parent = parent.id)
        completer.setComplete(taskDao.fetch(parent.id)!!, true)

        suggester.restore(parent.id)

        assertFalse(taskDao.fetch(parent.id)!!.isCompleted)
        assertFalse(taskDao.fetch(child.id)!!.isCompleted)
    }

    @Test
    fun restoreRefusesWhatCannotBeSuggested() = runBlocking {
        val open = task("Open")
        val recurring = task("Wekelijks", completedAt = 100) { recurrence = "FREQ=WEEKLY" }
        assertNull(suggester.restore(open.id))
        assertNull(suggester.restore(recurring.id))
        assertNull(suggester.restore(12345))
        assertTrue(taskDao.fetch(recurring.id)!!.isCompleted)
    }
}
