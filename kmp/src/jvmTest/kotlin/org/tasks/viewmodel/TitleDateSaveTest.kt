package org.tasks.viewmodel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.tasks.data.entity.Alarm
import org.tasks.data.entity.Task
import org.tasks.preferences.TaskDefaultSettings
import org.tasks.time.DateTime
import org.tasks.time.DateTimeUtils2

@OptIn(ExperimentalCoroutinesApi::class)
class TitleDateSaveTest : TaskEditViewModelFixture() {
    private val tomorrowAtNine = DateTime(2026, 12, 17, 9, 0, 1).millis

    @Before
    fun fixClock() = DateTimeUtils2.setCurrentMillisFixed(DateTime(2026, 12, 16, 10, 15).millis)

    @After
    fun restoreClock() = DateTimeUtils2.setCurrentMillisSystem()

    @Test
    fun previewDoesNotChangeTheTaskUntilSave() = runTest(testDispatcher) {
        stubTaskDefaults(
            defaultHideUntil = Task.HIDE_UNTIL_DUE_TIME,
            defaultAlarms = listOf(Alarm.whenStarted(0), Alarm.whenDue(0)),
        )
        initializeNew()
        viewModel.setTitle("trash 9am", "en")
        val preview = viewModel.state.value
        assertEquals("trash 9am", preview.task.title)
        assertEquals(tomorrowAtNine, preview.titleDate?.dueDate)
        assertFalse(preview.task.hasDueDate())
        assertFalse(preview.task.hasStartDate())
        assertTrue(preview.alarms.isEmpty())

        assertTrue(viewModel.saveCurrentTask())
        val saved = createdRows.getValue(NEW_TASK_ID)
        assertEquals("trash", saved.title)
        assertEquals(tomorrowAtNine, saved.dueDate)
        assertTrue(saved.hasDueTime())
        assertEquals(saved.dueDate, saved.hideUntil)
        verify(alarmService).synchronizeAlarms(NEW_TASK_ID, mutableSetOf(Alarm.whenStarted(0), Alarm.whenDue(0)))
        assertNull(viewModel.state.value.titleDate)
        assertFalse(viewModel.state.value.hasChanges)
    }

    @Test
    fun teardownSavesTheSameSpanishPreview() = runTest(testDispatcher) {
        initializeNew()
        viewModel.setTitle("Sacar basura mañana a las 9", "es")
        viewModel.onCleared()
        advanceUntilIdle()
        val saved = createdRows.getValue(NEW_TASK_ID)
        assertEquals("Sacar basura", saved.title)
        assertEquals(tomorrowAtNine, saved.dueDate)
    }

    @Test
    fun allDayStaysAllDayAndOnlyTheSuffixIsRemoved() = runTest(testDispatcher) {
        initializeNew()
        viewModel.setTitle("📞 Call  Ana tomorrow  ", "en")
        viewModel.save()
        advanceUntilIdle()
        val saved = createdRows.getValue(NEW_TASK_ID)
        assertEquals("📞 Call  Ana", saved.title)
        assertEquals(DateTime(2026, 12, 17, 12).millis, saved.dueDate)
        assertFalse(saved.hasDueTime())
    }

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
    fun manuallyClearingADateWinsEvenAfterRetyping() = runTest(testDispatcher) {
        initializeNew()
        viewModel.setTitle("Call tomorrow", "en")
        viewModel.setDueDate(tomorrowAtNine)
        viewModel.setDueDate(0)
        viewModel.setTitle("Call Ana tomorrow", "en")
        assertTrue(viewModel.saveCurrentTask())
        val saved = createdRows.getValue(NEW_TASK_ID)
        assertEquals("Call Ana tomorrow", saved.title)
        assertFalse(saved.hasDueDate())
    }

    @Test
    fun defaultRecurrenceAndDueDateWin() = runTest(testDispatcher) {
        whenever(appPreferences.taskDefaults()).thenReturn(
            TaskDefaultSettings(defaultAlarms = emptyList(), defaultRecurrence = "FREQ=DAILY"),
        )
        initializeNew()
        viewModel.setTitle("Call tomorrow", "en")
        assertTrue(viewModel.saveCurrentTask())
        val saved = createdRows.getValue(NEW_TASK_ID)
        assertEquals("Call tomorrow", saved.title)
        assertEquals("FREQ=DAILY", saved.recurrence)
        assertEquals(DateTime(2026, 12, 16, 12).millis, saved.dueDate)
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
        viewModel.setTitle("Call tomorrow", "en")
        assertNull(viewModel.state.value.titleDate)
    }

    @Test
    fun notesEditedDuringSaveSurviveAlongsideTheParsedDate() = runTest(testDispatcher) {
        initializeNew()
        viewModel.setTitle("trash 9am", "en")
        whenever(appPreferences.isDefaultDueTimeEnabled()).thenAnswer {
            viewModel.setDescription("Edited during save")
            false
        }
        assertTrue(viewModel.saveCurrentTask())
        val current = viewModel.state.value.task
        assertEquals("Edited during save", current.notes)
        assertEquals("trash", current.title)
        assertEquals(tomorrowAtNine, current.dueDate)
        assertTrue(viewModel.state.value.hasChanges)
    }

    @Test
    fun failedInsertKeepsTheRawTitleAndPreview() = runTest(testDispatcher) {
        initializeNew()
        whenever(taskDao.createNew(any())).thenThrow(RuntimeException("db error"))
        viewModel.setTitle("trash 9am", "en")
        assertFalse(viewModel.saveCurrentTask())
        assertEquals("trash 9am", viewModel.state.value.task.title)
        assertNotNull(viewModel.state.value.titleDate)
    }
}
