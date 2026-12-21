package org.tasks.viewmodel

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.TaskListTest
import org.tasks.data.TaskListQuery
import org.tasks.filters.usesManualOrder
import org.tasks.preferences.DefaultQueryPreferences
import org.tasks.tasklist.SectionedDataSource
import org.tasks.tasklist.SectionedDataSource.Companion.HEADER_COMPLETED

/** A list in its own manual order, run through the real query and the view model's data source. */
class ManualOrderCompletedSectionTest : TaskListTest() {
    private fun manual(
        showCompleted: Boolean = true,
        atBottom: Boolean = true,
    ) = DefaultQueryPreferences().apply {
        isManualSort = true
        this.showCompleted = showCompleted
        completedTasksAtBottom = atBottom
    }

    private suspend fun list(
        prefs: DefaultQueryPreferences = manual(),
        collapsed: Set<Long> = TaskListViewModel.State().collapsed,
    ): SectionedDataSource =
        TaskListViewModel.sectionedDataSource(
            tasks = taskDao.fetchTasks(TaskListQuery.getQuery(prefs, filter)),
            filter = filter,
            prefs = prefs,
            collapsed = collapsed,
        )

    private fun SectionedDataSource.render(): List<String> = (0 until size).map {
        when {
            !isHeader(it) -> getItem(it).title!!
            getHeaderValue(it) != HEADER_COMPLETED -> "group"
            getSection(it).collapsed -> "[completed +]"
            else -> "[completed -]"
        }
    }

    private suspend fun shopping() {
        newTask("milk")
        newTask(DONE, completed = true)
        newTask("bread")
        newTask("eggs")
    }

    @Test
    fun manualOrderUsesTheCompletedSection() {
        assertTrue(filter.usesManualOrder(manual()))
        assertFalse(filter.usesManualOrder(DefaultQueryPreferences()))
    }

    @Test
    fun completedSectionIsCollapsedByDefault() = runBlocking {
        shopping()

        assertEquals(listOf("milk", "bread", "eggs", "[completed +]"), list().render())
    }

    @Test
    fun expandedSectionShowsTheCompletedTasks() = runBlocking {
        shopping()

        assertEquals(
            listOf("milk", "bread", "eggs", "[completed -]", DONE),
            list(collapsed = emptySet()).render(),
        )
    }

    @Test
    fun noOtherHeadersInManualOrder() = runBlocking {
        newTask("a", dueDate = COMPLETED_AT)
        newTask("b")

        assertEquals(listOf("a", "b"), list().render())
    }

    @Test
    fun showCompletedOffHidesThemCompletely() = runBlocking {
        shopping()

        assertEquals(listOf("milk", "bread", "eggs"), list(manual(showCompleted = false)).render())
    }

    @Test
    fun completedAtBottomOffKeepsTheOldBehaviour() = runBlocking {
        shopping()

        assertEquals(
            listOf("milk", DONE, "bread", "eggs"),
            list(manual(atBottom = false)).render(),
        )
    }

    @Test
    fun subtasksFollowTheirParent() = runBlocking {
        val open = newTask(PARENT)
        newTask("done child", parent = open.id, completed = true)
        val done = newTask(DONE_ROOT, completed = true)
        newTask("open child of done", parent = done.id)

        val source = list(collapsed = emptySet())

        assertEquals(
            listOf(PARENT, "done child", "[completed -]", DONE_ROOT, "open child of done"),
            source.render(),
        )
        // a completed subtask of an open task stays draggable above the header
        assertFalse(source.isInCompletedSection(1))
        assertTrue(source.isInCompletedSection(3))
        assertTrue(source.isInCompletedSection(4))
    }

    @Test
    fun dragPositionsOfOpenTasksAreTheSameWithTheHeader() = runBlocking {
        shopping()
        val withHeader = list(collapsed = emptySet())
        val withoutCompleted = list(manual(showCompleted = false))

        (0 until withoutCompleted.size).forEach {
            assertEquals(withoutCompleted.getItem(it).id, withHeader.getItem(it).id)
            assertFalse(withHeader.isHeader(it))
        }
        assertTrue(withHeader.isHeader(withoutCompleted.size))
    }
}
