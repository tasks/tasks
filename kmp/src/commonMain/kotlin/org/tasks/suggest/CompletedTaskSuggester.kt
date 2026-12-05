package org.tasks.suggest

import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Task
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCompleter

/** Reads the completed tasks to suggest, and puts a chosen one back on its list. */
class CompletedTaskSuggester(
    private val taskDao: TaskDao,
    private val taskCompleter: TaskCompleter,
    private val preferences: TasksPreferences,
) {
    suspend fun enabled(): Boolean = preferences.get(TasksPreferences.suggestCompletedTasks, true)

    suspend fun setEnabled(enabled: Boolean) = preferences.set(TasksPreferences.suggestCompletedTasks, enabled)

    /** The completed tasks of list [calendar] to match against; none when switched off. */
    suspend fun candidates(calendar: String?): List<Task> =
        if (calendar.isNullOrBlank() || !enabled()) {
            emptyList()
        } else {
            taskDao.completedInList(calendar, CompletedSuggestions.CANDIDATES)
        }

    /**
     * Mark task [id] as not completed, as un-ticking it in the list does (so it syncs like any
     * other change); its notes, attachments and subtasks stay. No new task is made. Returns the
     * task, or null if it can no longer be suggested (gone, deleted, already open, recurring...).
     */
    suspend fun restore(id: Long): Task? {
        val task = taskDao.fetch(id)?.takeIf { CompletedSuggestions.isCandidate(it) } ?: return null
        taskCompleter.setComplete(task, false)
        return taskDao.fetch(id)
    }
}
