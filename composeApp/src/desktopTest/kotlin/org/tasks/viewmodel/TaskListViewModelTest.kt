package org.tasks.viewmodel

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verifyBlocking
import org.tasks.InMemoryDataStore
import org.tasks.MainDispatcherRule
import org.tasks.TaskListTest
import org.tasks.data.TaskContainer
import org.tasks.data.entity.Task
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCompleter
import org.tasks.tasklist.HeaderFormatter

class TaskListViewModelTest : TaskListTest() {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private val taskCompleter = mock<TaskCompleter>()

    private fun complete(task: Task) = runBlocking {
        val viewModels = ViewModelStore()
        val viewModel = TaskListViewModel(
            taskDao = taskDao,
            taskDeleter = mock(),
            deletionDao = mock(),
            taskSaver = mock(),
            taskCompleter = taskCompleter,
            tasksPreferences = TasksPreferences(InMemoryDataStore()),
            headerFormatter = HeaderFormatter(mock(), mock()),
        )
        viewModels.put("vm", viewModel)
        viewModel.onCompleteTask(TaskContainer(task = task), true)
        viewModels.clear()
        withTimeout(10_000) { viewModel.viewModelScope.coroutineContext.job.join() }
    }

    @Test
    fun completesATask() {
        val task = Task(id = 1)

        complete(task)

        verifyBlocking(taskCompleter) { setComplete(task, true) }
    }

    @Test
    fun leavesReadOnlyTasksAlone() {
        complete(Task(id = 1, readOnly = true))

        verifyBlocking(taskCompleter, never()) { setComplete(any<Task>(), any(), any()) }
    }
}
