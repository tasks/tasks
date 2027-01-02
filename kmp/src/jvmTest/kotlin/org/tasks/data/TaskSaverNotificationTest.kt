package org.tasks.data

import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.tasks.data.entity.Task
import org.tasks.notifications.CancelReason
import org.tasks.notifications.Notifier

class TaskSaverNotificationTest {
    private val notifier: Notifier = mock()
    private val taskSaver = TaskSaver(
        taskDao = mock(),
        refreshBroadcaster = mock(),
        notifier = notifier,
        locationService = mock(),
        timerPlugin = mock(),
        backgroundWork = mock(),
        caldavDao = mock(),
    )
    private val task = Task(id = 42L, title = "Buy milk", priority = Task.Priority.LOW)
    private val renamedTask = task.copy(title = "Buy bread")

    @Test
    fun priorityChangeRefreshesTheReminderAndStillChecksForDueAlarms() = runTest {
        taskSaver.afterSave(task.copy(priority = Task.Priority.HIGH), task)

        verify(notifier).refreshNotification(task.id)
        verify(notifier).triggerNotifications()
    }

    @Test
    fun titleChangeRefreshesTheReminder() = runTest {
        taskSaver.afterSave(renamedTask, task)

        verify(notifier).refreshNotification(task.id)
    }

    @Test
    fun changingBothTitleAndPriorityRefreshesOnlyOnce() = runTest {
        taskSaver.afterSave(renamedTask.copy(priority = Task.Priority.HIGH), task)

        verify(notifier).refreshNotification(task.id)
    }

    @Test
    fun newTasksAndUnrelatedChangesDoNotRefreshReminders() = runTest {
        taskSaver.afterSave(task, null)
        taskSaver.afterSave(task.copy(estimatedSeconds = 60), task)

        verify(notifier, never()).refreshNotification(any())
    }

    @Test
    fun completedAndDeletedTasksDoNotRefreshReminders() = runTest {
        taskSaver.afterSave(renamedTask.copy(completionDate = 1L), task)
        taskSaver.afterSave(task.copy(priority = Task.Priority.HIGH, deletionDate = 1L), task)

        verify(notifier, never()).refreshNotification(any())
    }

    @Test
    fun movingTheDueDateIntoTheFutureCancelsEvenIfPriorityChanges() = runTest {
        taskSaver.afterSave(task.copy(priority = Task.Priority.HIGH, dueDate = Long.MAX_VALUE), task)

        verify(notifier).cancel(task.id, CancelReason.DUE_DATE_CHANGE)
        verify(notifier, never()).refreshNotification(any())
    }
}
