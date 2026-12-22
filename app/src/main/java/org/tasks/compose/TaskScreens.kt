package org.tasks.compose

import org.tasks.TaskEditDestination
import org.tasks.preferences.Preferences
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TaskScreens @Inject constructor(
    private val preferences: Preferences,
) {
    val useNewTaskList: Boolean
        get() = preferences.useNewTaskScreens

    fun useNewEditor(destination: TaskEditDestination): Boolean = when {
        destination.isSubtaskDraft -> true
        !preferences.useNewTaskScreens -> false
        destination.taskId > 0 -> true
        else -> !destination.draftHasPlaceOrAttachments
    }
}
