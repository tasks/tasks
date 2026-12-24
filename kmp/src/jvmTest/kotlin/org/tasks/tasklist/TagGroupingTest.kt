package org.tasks.tasklist

import com.todoroo.astrid.core.SortHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.TaskContainer
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task

class TagGroupingTest {
    private val tags = listOf(
        TagData(id = 10, remoteId = "home", name = "Home"),
        TagData(id = 20, remoteId = "shopping", name = "Shopping"),
        TagData(id = 30, remoteId = "work", name = "Work"),
    )

    private val root = TaskContainer(Task(id = 1, title = "Dinner"), tagsString = "home,work", children = 2)
    private val child = TaskContainer(Task(id = 2, parent = 1, title = "Buy vegetables"), tagsString = "shopping,home", indent = 1)
    private val other = TaskContainer(Task(id = 3, parent = 1, title = "Set table"), indent = 1)
    private val tasks = listOf(root, child, other)

    private fun group(mode: Int) = TagGrouping.group(tasks, tags, mode).associateBy { it.id }

    @Test
    fun parentModeKeepsAllDescendantsUnderEachRootTag() {
        val groups = group(SortHelper.GROUP_TAG_PARENT)
        assertEquals(setOf(10L, 30L), groups.keys)
        groups.values.forEach {
            assertEquals(listOf(1L, 2L, 3L), it.rows.map { row -> row.task.id })
            assertEquals(listOf(0, 1, 1), it.rows.map { row -> row.task.indent })
        }
    }

    @Test
    fun independentModeUsesOnlyEachTasksOwnTags() {
        val groups = group(SortHelper.GROUP_TAG_INDEPENDENT)
        assertEquals(listOf(1L, 2L), groups.getValue(10).rows.map { it.task.id })
        assertEquals(listOf(2L), groups.getValue(20).rows.map { it.task.id })
        assertEquals(listOf(3L), groups.getValue(0).rows.map { it.task.id })
        assertTrue(groups.values.flatMap { it.rows }.all { it.task.indent == 0 })
    }

    @Test
    fun hybridModeKeepsHierarchyAndAddsOnlyMissingTagReferences() {
        val groups = group(SortHelper.GROUP_TAG_HYBRID)
        assertEquals(listOf(1L, 2L, 3L), groups.getValue(10).rows.map { it.task.id })
        assertEquals(listOf(1L, 2L, 3L), groups.getValue(30).rows.map { it.task.id })
        val reference = groups.getValue(20).rows.single()
        assertEquals(2L, reference.task.id)
        assertEquals(1L, reference.task.parent)
        assertEquals("Dinner", reference.parentTitle)
        assertEquals(0, reference.task.indent)
        assertEquals(1, child.indent)
    }

    @Test
    fun repeatedTaskRowsHaveDistinctKeysAndCollapsedGroupDoesNotHideOtherCopies() {
        val data = SectionedDataSource(tasks, groupMode = SortHelper.GROUP_TAG_HYBRID, tags = tags, collapsed = setOf(10))
        val keys = (0 until data.size).map(data::rowKey)
        assertEquals(keys.size, keys.toSet().size)
        assertTrue((0 until data.size).any { !data.isHeader(it) && data.getItem(it).id == 2L })
    }

    @Test
    fun completedChildMovesExactlyOnceToCompletedInAllModes() {
        val completedChild = child.copy(task = child.task.copy(completionDate = 100L))
        val input = listOf(root, completedChild, other)
        for (mode in listOf(SortHelper.GROUP_TAG_PARENT, SortHelper.GROUP_TAG_HYBRID, SortHelper.GROUP_TAG_INDEPENDENT)) {
            val groups = TagGrouping.group(input, tags, mode).associateBy { it.id }
            val finished = groups.getValue(SectionedDataSource.HEADER_COMPLETED).rows
            assertEquals(listOf(2L), finished.map { it.task.id })
            assertEquals(0, finished.single().task.indent)
            assertEquals("Dinner", finished.single().parentTitle)
            assertTrue(groups.filterKeys { it != SectionedDataSource.HEADER_COMPLETED }
                .values.flatMap { it.rows }.none { it.task.id == 2L })
        }
    }

    @Test
    fun collapsedActiveParentDoesNotHideCompletedChildInCompletedGroup() {
        val foldedRoot = root.copy(task = root.task.copy(isCollapsed = true))
        val completedChild = child.copy(task = child.task.copy(completionDate = 100L))
        for (mode in listOf(SortHelper.GROUP_TAG_PARENT, SortHelper.GROUP_TAG_HYBRID)) {
            val groups = TagGrouping.group(listOf(foldedRoot, completedChild), tags, mode).associateBy { it.id }
            assertEquals(listOf(2L), groups.getValue(SectionedDataSource.HEADER_COMPLETED).rows.map { it.task.id })
            assertEquals(listOf(1L), groups.getValue(10).rows.map { it.task.id })
        }
    }

    @Test
    fun completedSubtreeRetainsHierarchyInParentAndHybridModes() {
        val completedChild = child.copy(task = child.task.copy(completionDate = 100L))
        val grandchild = TaskContainer(Task(id = 4, title = "Wash vegetables", parent = 2, completionDate = 100L), indent = 2)
        for (mode in listOf(SortHelper.GROUP_TAG_PARENT, SortHelper.GROUP_TAG_HYBRID)) {
            val group = TagGrouping.group(listOf(root, completedChild, grandchild), tags, mode)
                .single { it.id == SectionedDataSource.HEADER_COMPLETED }
            assertEquals(listOf(2L, 4L), group.rows.map { it.task.id })
            assertEquals(listOf(0, 1), group.rows.map { it.task.indent })
        }
    }

    @Test
    fun completedChildStaysInTagGroupWhenCompletedAtBottomDisabled() {
        val completedChild = child.copy(task = child.task.copy(completionDate = 100L))
        val groups = TagGrouping.group(listOf(root, completedChild), tags, SortHelper.GROUP_TAG_PARENT, completedAtBottom = false)
        assertTrue(groups.none { it.id == SectionedDataSource.HEADER_COMPLETED })
        assertTrue(groups.all { group -> group.rows.any { it.task.id == 2L } })
    }
}
