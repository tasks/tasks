package org.tasks

import androidx.navigation3.runtime.NavKey
import org.tasks.data.entity.Task

sealed interface OpenTask {
    data object Ignore : OpenTask

    data object Replace : OpenTask

    data object Stack : OpenTask

    data class Resume(val index: Int) : OpenTask
}

fun openTaskFromList(
    backStack: List<NavKey>,
    destination: TaskEditDestination,
    heldByEditor: Boolean,
    doomedByEditor: Boolean,
): OpenTask = when {
    backStack.lastOrNull() !is TaskEditDestination -> OpenTask.Replace
    doomedByEditor -> OpenTask.Ignore
    heldByEditor -> openSubtask(backStack, destination)
    else -> OpenTask.Replace
}

fun showTask(backStack: List<NavKey>, destination: TaskEditDestination): OpenTask {
    val top = backStack.lastOrNull()
    return if (top is TaskEditDestination && top.namesTheSameTaskAs(destination)) {
        OpenTask.Ignore
    } else {
        OpenTask.Replace
    }
}

fun replaceTask(backStack: List<NavKey>, destination: TaskEditDestination): OpenTask {
    val top = backStack.lastOrNull() as? TaskEditDestination ?: return OpenTask.Ignore
    return if (top.namesTheSameTaskAs(destination)) OpenTask.Ignore else OpenTask.Replace
}

fun <T> MutableList<T>.closeEditor(destination: TaskEditDestination) {
    if (lastOrNull() == destination) {
        removeLastOrNull()
    }
}

fun openSubtask(backStack: List<NavKey>, destination: TaskEditDestination): OpenTask {
    if (backStack.lastOrNull() !is TaskEditDestination) {
        return OpenTask.Ignore
    }
    val open = backStack.indexOfLast {
        it is TaskEditDestination && it.namesTheSameTaskAs(destination)
    }
    return if (open >= 0) OpenTask.Resume(open) else OpenTask.Stack
}

private fun TaskEditDestination.namesTheSameTaskAs(other: TaskEditDestination): Boolean =
    (other.taskId > 0 && taskId == other.taskId) ||
            (other.remoteId.isRealUuid && remoteId == other.remoteId)

private val String.isRealUuid: Boolean
    get() = isNotBlank() && this != Task.NO_UUID
