package org.tasks.data

import co.touchlab.kermit.Logger
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Tag
import org.tasks.data.entity.Task
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.TaskDefaultSettings

class NewTaskCreator(
    private val caldavDao: CaldavDao,
    private val tagDataDao: TagDataDao,
    private val appPreferences: AppPreferences,
    private val taskCreator: TaskCreator = TaskCreator(),
) {
    suspend fun create(remoteId: String, listId: Long?, tagUuid: String?, title: String? = null): Task {
        val defaults = appPreferences.taskDefaults()
        val task = taskCreator.createBlankTask(title = title, remoteId = remoteId).apply {
            applyDefaults(defaults)
            setDefaultReminders(defaults)
        }
        listId
            ?.let { caldavDao.getCalendarById(it) }
            ?.uuid
            ?.let { task.putTransitory(CaldavTask.KEY, it) }
        val tags = tagUuid?.let { tagDataDao.getByUuid(it) }?.let { listOf(it) }
            ?: defaults.defaultTags
                .takeIf { it.isNotEmpty() }
                ?.let { tagDataDao.getByUuid(it) }
                ?.sortedBy { it.name }
            ?: emptyList()
        task.putTransitory(Tag.KEY, ArrayList(tags.mapNotNull { it.name }))
        return task
    }

    private fun Task.applyDefaults(defaults: TaskDefaultSettings) {
        priority = defaults.defaultPriority
        dueDate = defaultDueDate(defaults.defaultDueDate)
        defaults.defaultRecurrence?.let {
            recurrence = it
            repeatFrom = if (defaults.defaultRecurrenceFrom == Task.RepeatFrom.COMPLETION_DATE) {
                Task.RepeatFrom.COMPLETION_DATE
            } else {
                Task.RepeatFrom.DUE_DATE
            }
            if (dueDate == 0L) {
                dueDate = createDueDate(Task.URGENCY_TODAY, 0)
            }
        }
    }

    private fun defaultDueDate(setting: Int): Long = try {
        createDueDate(setting, 0)
    } catch (e: IllegalArgumentException) {
        log.e(e) { "Unknown default due date $setting" }
        0
    }

    companion object {
        private val log = Logger.withTag("NewTaskCreator")
    }
}
