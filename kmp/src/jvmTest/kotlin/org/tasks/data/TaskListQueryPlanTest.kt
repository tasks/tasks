package org.tasks.data

import androidx.room3.useWriterConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.TaskListTest
import org.tasks.filters.MyTasksFilter

class TaskListQueryPlanTest : TaskListTest() {
    @Test
    fun flatListStatisticsDoNotCauseAScanForEachParent() = runBlocking {
        repeat(200) { newTask("Task $it") }
        val query = TaskListQuery.getQuery(preferences(), MyTasksFilter("My Tasks"))
        val expected = taskDao.fetchTasks(query)
        assertEquals(200, expected.size)
        val plan = db.useWriterConnection { connection ->
            connection.usePrepared("ANALYZE tasks") { it.step() }
            connection.usePrepared("EXPLAIN QUERY PLAN $query") { statement ->
                buildList {
                    while (statement.step()) add(statement.getText(3))
                }
            }
        }
        val recursiveStep = plan.dropWhile { it != "RECURSIVE STEP" }.drop(1).take(2)
        assertTrue(plan.joinToString("\n"), recursiveStep.any { "SEARCH tasks" in it && "parent=?" in it })
        assertEquals(expected, taskDao.fetchTasks(query))

        val parent = expected.first().task
        val child = newTask(CHILD, parent = parent.id)
        newTask("grandchild", parent = child.id)
        val rows = taskDao.fetchTasks(query)
        assertEquals(listOf(0, 1, 2), rows.take(3).map { it.indent })
        assertEquals(listOf(2, 1, 0), rows.take(3).map { it.children })
    }
}
