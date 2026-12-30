package org.tasks.data.db

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.runBlocking
import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Task
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FtsUpdateTriggersTest {
    private lateinit var db: Database
    private lateinit var taskDao: TaskDao

    @BeforeTest
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder<Database>()
            .setDriver(BundledSQLiteDriver())
            .addCallback(Database.CALLBACK)
            .build()
        taskDao = db.taskDao()
    }

    @AfterTest
    fun tearDown() {
        db.close()
    }

    @Test
    fun roomUpdateTriggersAreReplaced() = runBlocking<Unit> {
        val triggers = db.useWriterConnection { transactor ->
            transactor.usePrepared("SELECT name FROM sqlite_master WHERE type = 'trigger'") {
                buildList { while (it.step()) add(it.getText(0)) }
            }
        }

        assertTrue(triggers.none { it.startsWith("room_fts_content_sync_") && it.endsWith("_UPDATE") })
        assertTrue("task_fts_before_change" in triggers)
        assertTrue("task_fts_after_change" in triggers)
        assertTrue("room_fts_content_sync_task_fts_AFTER_INSERT" in triggers)
        assertTrue("room_fts_content_sync_task_fts_BEFORE_DELETE" in triggers)
    }

    @Test
    fun updatingAnUnindexedColumnDoesNotTouchTheIndex() = runBlocking<Unit> {
        val id = taskDao.createNew(Task(title = "Water the plants"))

        val changes = db.useWriterConnection { transactor ->
            transactor.usePrepared("SELECT total_changes()") { it.step(); it.getLong(0) }.let { before ->
                transactor.usePrepared("UPDATE tasks SET `order` = 5 WHERE _id = $id") { it.step() }
                transactor.usePrepared("SELECT total_changes()") { it.step(); it.getLong(0) } - before
            }
        }

        assertEquals(1, changes)
    }

    @Test
    fun rewritingUnchangedTextDoesNotTouchTheIndex() = runBlocking<Unit> {
        val id = taskDao.createNew(Task(title = "Water the plants", notes = "and the garden"))

        val changes = changesFrom("UPDATE tasks SET title = title, notes = notes, importance = 1 WHERE _id = $id")

        assertEquals(1, changes)
    }

    @Test
    fun roomUpdateWithUnchangedTextDoesNotTouchTheIndex() = runBlocking<Unit> {
        val id = taskDao.createNew(Task(title = "Water the plants"))
        val task = taskDao.fetch(id)!!

        val before = totalChanges()
        taskDao.update(task.copy(priority = Task.Priority.HIGH))

        assertEquals(1, totalChanges() - before)
        assertEquals(listOf(id), match("task_fts", "plants"))
    }

    @Test
    fun replacesTriggersFromPreReleaseBuilds() = runBlocking<Unit> {
        db.useWriterConnection { transactor ->
            transactor.usePrepared("DROP TRIGGER task_fts_after_change") { it.step() }
            transactor.usePrepared(
                "CREATE TRIGGER task_fts_after_update AFTER UPDATE OF title, notes ON tasks " +
                        "BEGIN INSERT INTO task_fts(rowid, title, notes) VALUES (NEW._id, NEW.title, NEW.notes); END"
            ) { it.step() }
            Database.FTS_UPDATE_TRIGGERS.forEach { sql -> transactor.usePrepared(sql) { it.step() } }
        }

        val triggers = triggers()
        assertTrue("task_fts_after_update" !in triggers)
        assertTrue("task_fts_after_change" in triggers)
    }

    @Test
    fun updatingTheTitleReindexes() = runBlocking<Unit> {
        val id = taskDao.createNew(Task(title = "Water the plants"))
        taskDao.update(taskDao.fetch(id)!!.copy(title = "Feed the cat"))

        assertEquals(listOf(id), match("task_fts", "cat"))
        assertEquals(emptyList(), match("task_fts", "plants"))
        assertEquals(listOf(id), match("task_word_fts", "cat"))
        assertEquals(emptyList(), match("task_word_fts", "plants"))
    }

    @Test
    fun updatingNotesReindexes() = runBlocking<Unit> {
        val id = taskDao.createNew(Task(title = "Groceries"))
        taskDao.update(taskDao.fetch(id)!!.copy(notes = "bananas"))

        assertEquals(listOf(id), match("task_fts", "bananas"))
        assertEquals(listOf(id), match("task_word_fts", "bananas"))
    }

    @Test
    fun indexSurvivesUnindexedUpdates() = runBlocking<Unit> {
        val id = taskDao.createNew(Task(title = "Water the plants"))
        taskDao.update(taskDao.fetch(id)!!.copy(priority = Task.Priority.HIGH, order = 3))

        assertEquals(listOf(id), match("task_fts", "plants"))
        db.useWriterConnection { transactor ->
            transactor.usePrepared("INSERT INTO task_fts(task_fts, rank) VALUES ('integrity-check', 1)") { it.step() }
            transactor.usePrepared("INSERT INTO task_word_fts(task_word_fts, rank) VALUES ('integrity-check', 1)") { it.step() }
        }
    }

    private suspend fun totalChanges(): Long =
        db.useWriterConnection { transactor ->
            transactor.usePrepared("SELECT total_changes()") { it.step(); it.getLong(0) }
        }

    private suspend fun changesFrom(sql: String): Long =
        db.useWriterConnection { transactor ->
            val before = transactor.usePrepared("SELECT total_changes()") { it.step(); it.getLong(0) }
            transactor.usePrepared(sql) { it.step() }
            transactor.usePrepared("SELECT total_changes()") { it.step(); it.getLong(0) } - before
        }

    private suspend fun triggers(): List<String> =
        db.useWriterConnection { transactor ->
            transactor.usePrepared("SELECT name FROM sqlite_master WHERE type = 'trigger'") {
                buildList { while (it.step()) add(it.getText(0)) }
            }
        }

    private suspend fun match(table: String, term: String): List<Long> =
        db.useWriterConnection { transactor ->
            transactor.usePrepared("SELECT rowid FROM $table WHERE $table MATCH ?") {
                it.bindText(1, term)
                buildList { while (it.step()) add(it.getLong(0)) }
            }
        }
}
