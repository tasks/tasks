package org.tasks.ui.editviewmodel

import com.natpryce.makeiteasy.MakeItEasy.with
import com.todoroo.astrid.ui.StartDateViewModel
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.R
import org.tasks.compose.pickers.DUE_TIME
import org.tasks.compose.pickers.NO_TIME
import org.tasks.compose.pickers.StartDate
import org.tasks.compose.pickers.StartDateSelection
import org.tasks.compose.pickers.startDateSelection
import org.tasks.data.entity.Task
import org.tasks.makers.TaskMaker
import org.tasks.makers.TaskMaker.newTask
import org.tasks.time.DateTime

@HiltAndroidTest
class TaskEditViewModelTest : BaseTaskEditViewModelTest() {
    @Test
    fun noChangesForNewTask() {
        setup(newTask())

        assertFalse(viewModel.hasChanges())
    }

    @Test
    fun dontSaveTaskWithoutChanges() = runBlocking {
        setup(newTask())

        assertFalse(save())

        assertTrue(taskDao.getAll().isEmpty())
    }

    @Test
    fun dontSaveTaskTwice() = runBlocking {
        setup(newTask())

        viewModel.setPriority(Task.Priority.HIGH)

        assertTrue(save())

        assertFalse(viewModel.save())
    }

    @Test
    fun noChangesWhenDueTimeStartAppliedToPersistedTask() = runBlocking {
        val noon = DateTime(2021, 2, 4, 12, 0, 0, 0).millis
        val task = newTask(with(TaskMaker.DUE_DATE, DateTime(2021, 2, 4, 12, 0))).apply {
            hideUntil = dueDate
        }
        taskDao.createNew(task)
        setup(task)

        assertFalse(viewModel.hasChanges())

        // the value StartDateControlSet.applySelected() passes on initial composition
        val resolvedStart = StartDateViewModel(preferences).apply {
            init(
                dueDate = viewModel.dueDate.value,
                startDate = viewModel.startDate.value,
                isNew = viewModel.viewState.value.isNew
            )
        }.getSelectedValue(viewModel.dueDate.value)
        assertEquals(noon, resolvedStart) // precondition: the resolver returns the noon start
        viewModel.setStartDate(resolvedStart)

        assertFalse(viewModel.hasChanges())
        assertEquals(noon, viewModel.startDate.value)
        assertFalse(save())
        assertEquals(noon, taskDao.fetch(task.id)!!.hideUntil)
    }

    @Test
    fun dueTimeStartKeptWhenAllDayDueDateSetOnNewTask() {
        preferences.setString(R.string.p_default_hideUntil_key, Task.HIDE_UNTIL_DUE_TIME.toString())
        val noon = DateTime(2021, 2, 4, 12, 0, 0, 0).millis
        setup(newTask())

        // StartDateControlSet initializes the picker while both dates are zero
        val startDateViewModel = StartDateViewModel(preferences).apply {
            init(
                dueDate = viewModel.dueDate.value,
                startDate = viewModel.startDate.value,
                isNew = viewModel.viewState.value.isNew
            )
        }
        assertEquals(DUE_TIME, startDateViewModel.selectedDay.value) // precondition: start defaults to "Due time"

        // the user picks a fixed all-day due date inside the editor
        viewModel.setDueDate(DateTime(2021, 2, 4, 0, 0, 0, 0).millis)
        assertEquals(noon, viewModel.dueDate.value) // precondition: all-day due date is stored as local noon

        // what StartDateControlSet.applySelected() does when dueDate changes, without reinitializing the picker
        viewModel.setStartDate(startDateViewModel.getSelectedValue(viewModel.dueDate.value))

        assertEquals(
            StartDateSelection(StartDate.DueTime, NO_TIME),
            startDateSelection(viewModel.startDate.value, viewModel.dueDate.value)
        )
        assertEquals(noon, viewModel.startDate.value)
        assertFalse(Task.hasDueTime(viewModel.startDate.value))
    }
}
