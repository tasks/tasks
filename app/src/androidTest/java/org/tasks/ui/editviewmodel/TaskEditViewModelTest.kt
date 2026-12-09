package org.tasks.ui.editviewmodel

import com.natpryce.makeiteasy.MakeItEasy.with
import com.todoroo.astrid.ui.StartDateViewModel
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
}