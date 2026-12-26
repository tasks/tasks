package org.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SortSettingsKeyTest {
    @Test
    fun everyListSharesOneSortSheetWithoutPerListSort() {
        assertEquals(
            sortSettingsKey(null, "list-a", perListSort = false),
            sortSettingsKey(null, "list-b", perListSort = false),
        )
    }

    @Test
    fun theTaskListUsesTheDefaultKeyWithoutPerListSort() {
        assertNull(sortSettingsKey(null, "list-a", perListSort = false))
    }

    @Test
    fun theBoardKeepsItsOwnSortSheetWithoutPerListSort() {
        assertEquals("board", sortSettingsKey("board", "list-a", perListSort = false))
    }

    @Test
    fun eachListGetsItsOwnSortSheetWithPerListSort() {
        assertNotEquals(
            sortSettingsKey(null, "list-a", perListSort = true),
            sortSettingsKey(null, "list-b", perListSort = true),
        )
    }
}
