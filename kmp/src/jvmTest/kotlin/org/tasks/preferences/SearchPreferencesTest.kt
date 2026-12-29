package org.tasks.preferences

import com.todoroo.astrid.core.SortHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.InMemoryDataStore

class SearchPreferencesTest {
    private val global = DefaultQueryPreferences().apply {
        sortMode = SortHelper.SORT_DUE
        groupMode = SortHelper.SORT_DUE
        subtaskMode = SortHelper.SORT_ALPHA
        showCompletedSubtasks = false
        completedTasksAtBottom = true
        showHidden = false
        showCompleted = false
        isManualSort = true
    }
    private val tasksPreferences = TasksPreferences(InMemoryDataStore())
    private val search = SearchPreferences(global, tasksPreferences)

    @Test
    fun sortsByBestMatchUntilChanged() {
        assertEquals(SortHelper.SORT_BEST_MATCH, search.sortMode)

        search.sortMode = SortHelper.SORT_ALPHA

        assertEquals(SortHelper.SORT_ALPHA, SearchPreferences(global, tasksPreferences).sortMode)
        assertEquals(SortHelper.SORT_DUE, global.sortMode)
    }

    @Test
    fun everythingButTheSortAndSwitchesIsFixed() {
        search.groupMode = SortHelper.SORT_DUE
        search.subtaskMode = SortHelper.SORT_ALPHA
        search.showCompletedSubtasks = false
        search.isManualSort = true

        assertEquals(SortHelper.GROUP_NONE, search.groupMode)
        assertEquals(SortHelper.SORT_MANUAL, search.subtaskMode)
        assertTrue(search.showCompletedSubtasks)
        assertFalse(search.isManualSort)
    }

    @Test
    fun showsUnstartedAndCompletedUntilSwitchedOff() {
        assertTrue(search.showHidden)
        assertTrue(search.showCompleted)

        search.showHidden = false
        search.showCompleted = false

        val reloaded = SearchPreferences(global, tasksPreferences)
        assertFalse(reloaded.showHidden)
        assertFalse(reloaded.showCompleted)
        global.showHidden = true
        global.showCompleted = true
        assertFalse(reloaded.showHidden)
        assertFalse(reloaded.showCompleted)
    }

    @Test
    fun bestMatchKeepsCompletedTasksInPlaceUntilSwitchedOn() {
        assertFalse(search.completedTasksAtBottom)

        search.completedTasksAtBottom = true

        assertTrue(SearchPreferences(global, tasksPreferences).completedTasksAtBottom)
    }

    @Test
    fun otherSortsMoveCompletedTasksToTheBottomUntilSwitchedOff() {
        search.sortMode = SortHelper.SORT_ALPHA
        assertTrue(search.completedTasksAtBottom)

        search.completedTasksAtBottom = false

        assertFalse(SearchPreferences(global, tasksPreferences).completedTasksAtBottom)
    }

    @Test
    fun bestMatchAndOtherSortsSaveCompletedAtBottomSeparately() {
        search.completedTasksAtBottom = true
        search.sortMode = SortHelper.SORT_ALPHA
        search.completedTasksAtBottom = false

        assertFalse(search.completedTasksAtBottom)
        search.sortMode = SortHelper.SORT_BEST_MATCH
        assertTrue(search.completedTasksAtBottom)
    }
}
