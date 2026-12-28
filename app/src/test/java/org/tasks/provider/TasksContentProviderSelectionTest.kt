package org.tasks.provider

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TasksContentProviderSelectionTest {
    private val columns = setOf("_id", "title", "completed", "hideUntil", "cdl_id")

    private fun safe(selection: String?) = isSafeSelection(selection, columns)

    @Test
    fun allowsTodoAgendaSelection() {
        assertTrue(safe("completed = 0 AND hideUntil <= 1767225600000 AND cdl_id IN (1,2,3)"))
    }

    @Test
    fun allowsEmptySelection() {
        assertTrue(safe(null))
        assertTrue(safe(""))
    }

    @Test
    fun rejectsUnion() {
        assertFalse(safe("1=1 UNION SELECT cda_password, 1, 1, 1, 1 FROM caldav_accounts"))
    }

    @Test
    fun rejectsSubquery() {
        assertFalse(safe("_id IN (SELECT _id FROM caldav_accounts)"))
    }

    @Test
    fun rejectsFunctionsStringsAndComments() {
        assertFalse(safe("randomblob(1000000000)"))
        assertFalse(safe("title = 'x'"))
        assertFalse(safe("completed = 0 -- "))
        assertFalse(safe("completed = 0; DROP TABLE tasks"))
    }

    @Test
    fun rejectsUnknownColumns() {
        assertFalse(safe("cda_password IS NOT NULL"))
    }

    @Test
    fun allowsNegativeNumbers() {
        assertTrue(safe("hideUntil > -1"))
    }

    @Test
    fun rejectsLongSelection() {
        assertFalse(safe("_id IN (" + List(5000) { "1" }.joinToString(",") + ")"))
    }
}
