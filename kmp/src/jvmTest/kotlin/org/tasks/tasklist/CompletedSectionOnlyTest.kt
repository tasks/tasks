package org.tasks.tasklist

import com.todoroo.astrid.core.SortHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.TaskContainer
import org.tasks.data.entity.Task
import org.tasks.tasklist.SectionedDataSource.Companion.HEADER_COMPLETED
import org.tasks.viewmodel.TaskListViewModel

/** Manual order: no group headers, only the "Completed" section at the bottom. */
class CompletedSectionOnlyTest {
    private var nextId = 1L

    private fun task(title: String, completed: Boolean = false, group: Long? = null) =
        TaskContainer(
            task = Task(id = nextId++, title = title),
            parentComplete = completed,
            sortGroup = group,
        )

    private fun dataSource(
        vararg tasks: TaskContainer,
        collapsed: Set<Long> = emptySet(),
        completedAtBottom: Boolean = true,
        groupMode: Int = SortHelper.SORT_DUE,
    ) = SectionedDataSource(
        tasks = tasks.toList(),
        groupMode = groupMode,
        collapsed = collapsed,
        completedAtBottom = completedAtBottom,
        completedSectionOnly = true,
    )

    private fun SectionedDataSource.render(): List<String> = (0 until size).map {
        when {
            !isHeader(it) -> getItem(it).title!!
            getHeaderValue(it) == HEADER_COMPLETED ->
                if (getSection(it).collapsed) "completed(collapsed)" else "completed"
            else -> "group"
        }
    }

    @Test
    fun onlyCompletedTasksGetASection() {
        val source = dataSource(task("a"), task("b"), task("x", completed = true))

        assertEquals(listOf("a", "b", "completed", "x"), source.render())
    }

    @Test
    fun sortGroupsAreIgnored() {
        // astrid order queries still fill sort_group from the group preference
        val source = dataSource(
            task("a", group = 1),
            task("b", group = 2),
            task("x", completed = true, group = 3),
        )

        assertEquals(listOf("a", "b", "completed", "x"), source.render())
    }

    @Test
    fun groupModeNoneStillGetsTheCompletedSection() {
        val source = dataSource(
            task("a"),
            task("x", completed = true),
            groupMode = SortHelper.GROUP_NONE,
        )

        assertEquals(listOf("a", "completed", "x"), source.render())
    }

    @Test
    fun noSectionWithoutCompletedTasks() {
        val source = dataSource(task("a"), task("b"))

        assertEquals(listOf("a", "b"), source.render())
        assertFalse(source.isHeader(0))
    }

    @Test
    fun onlyCompletedTasks() {
        val source = dataSource(task("x", completed = true), task("y", completed = true))

        assertEquals(listOf("completed", "x", "y"), source.render())
    }

    @Test
    fun noSectionWhenCompletedAreNotAtTheBottom() {
        val source = dataSource(
            task("a"),
            task("x", completed = true),
            task("b"),
            completedAtBottom = false,
        )

        assertEquals(listOf("a", "x", "b"), source.render())
    }

    @Test
    fun collapsedByDefault() {
        val defaults = TaskListViewModel.State().collapsed
        assertEquals(setOf(HEADER_COMPLETED), defaults)

        val source = dataSource(
            task("a"),
            task("x", completed = true),
            task("y", completed = true),
            collapsed = defaults,
        )

        assertEquals(listOf("a", "completed(collapsed)"), source.render())
        assertEquals(1, source.taskCount)
    }

    @Test
    fun groupsAreNotEnabled() {
        // the rows keep showing as without groups and drag and drop does not change sort groups
        val source = dataSource(task("a"), task("x", completed = true))

        assertFalse(source.groupsEnabled)
    }

    @Test
    fun openTaskPositionsAreUnchangedByTheHeader() {
        val open = listOf(task("a"), task("b"), task("c"))
        val done = listOf(task("x", completed = true), task("y", completed = true))
        val expanded = dataSource(*(open + done).toTypedArray())
        val collapsed = dataSource(*(open + done).toTypedArray(), collapsed = setOf(HEADER_COMPLETED))

        for (source in listOf(expanded, collapsed)) {
            open.forEachIndexed { index, task ->
                assertEquals(task.id, source.getItem(index).id)
                assertFalse(source.isInCompletedSection(index))
            }
            assertTrue(source.isHeader(3))
            assertFalse(source.isInCompletedSection(3))
        }
        // rows under the header are one further down
        assertEquals(done[0].id, expanded.getItem(4).id)
        assertEquals(done[1].id, expanded.getItem(5).id)
        assertTrue(expanded.isInCompletedSection(4))
        assertTrue(expanded.isInCompletedSection(5))
        assertFalse(expanded.isInCompletedSection(6))
        assertFalse(expanded.isInCompletedSection(-1))
    }

    @Test
    fun movingAnOpenTaskKeepsTheHeaderInPlace() {
        // what DragAndDropRecyclerAdapter.moved does after a drop: removeAt(from), add(to)
        val source = dataSource(
            task("a"),
            task("b"),
            task("c"),
            task("x", completed = true),
        )

        val moved = source.removeAt(0)
        source.add(2, moved)

        assertEquals(listOf("b", "c", "a", "completed", "x"), source.render())
    }

    @Test
    fun otherSortModesAreUnchanged() {
        val source = SectionedDataSource(
            tasks = listOf(task("a", group = 0), task("x", completed = true)),
            groupMode = SortHelper.GROUP_NONE,
        )

        assertEquals(listOf("a", "x"), source.render())
        assertFalse(source.isInCompletedSection(1))
    }
}
