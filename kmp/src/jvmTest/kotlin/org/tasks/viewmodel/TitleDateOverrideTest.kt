package org.tasks.viewmodel

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleDateOverrideTest : TaskEditViewModelFixture() {
    @Test
    fun dismissalSticksAcrossEditsAndSave() = runTest(testDispatcher) {
        initializeNew()
        viewModel.setTitle("Read tomorrow", "en")
        viewModel.dismissTitleDate()
        viewModel.setTitle("Read about tomorrow", "en")
        assertTrue(viewModel.saveCurrentTask())
        val saved = createdRows.getValue(NEW_TASK_ID)
        assertEquals("Read about tomorrow", saved.title)
        assertFalse(saved.hasDueDate())
    }

    @Test
    fun manuallyAddingRecurrenceCancelsThePreview() = runTest(testDispatcher) {
        initializeNew()
        viewModel.setTitle("Run Friday", "en")
        viewModel.setRecurrence("FREQ=WEEKLY")
        assertTrue(viewModel.saveCurrentTask())
        val saved = createdRows.getValue(NEW_TASK_ID)
        assertEquals("Run Friday", saved.title)
        assertEquals("FREQ=WEEKLY", saved.recurrence)
    }

    @Test
    fun existingTaskNeverParsesEdits() = runTest(testDispatcher) {
        initializeExisting()
        viewModel.setTitle("Visit tomorrow", "en")
        assertNull(viewModel.state.value.titleDate)
    }
}
