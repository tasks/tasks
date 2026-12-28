package org.tasks

import androidx.navigation3.runtime.NavKey

internal fun List<NavKey>.acceptsLaunch(closeSearch: Boolean): Boolean {
    val listIndex = launchListIndex(closeSearch)
    return listIndex >= 0 && drop(listIndex + 1).all { it.isDisplacedByLaunch }
}

internal fun MutableList<NavKey>.popForLaunch(closeSearch: Boolean): Boolean {
    if (!acceptsLaunch(closeSearch)) {
        return false
    }
    val listIndex = launchListIndex(closeSearch)
    while (size > listIndex + 1) {
        removeLastOrNull()
    }
    return true
}

private fun List<NavKey>.launchListIndex(closeSearch: Boolean): Int =
    if (closeSearch) {
        indexOfLast { it is TaskListDestination }
    } else {
        indexOfLast { it.isTaskListPane }
    }

private val NavKey.isDisplacedByLaunch: Boolean
    get() = when (this) {
        is TaskEditDestination,
        SearchDestination,
        SettingsDestination,
        LinkDesktopDestination,
        CaldavSignInDestination,
        EtebaseSignInDestination,
        BoardDestination -> true
        else -> false
    }

internal fun List<NavKey>.hasLaunchedTask(remoteId: String): Boolean =
    any { it is TaskEditDestination && it.remoteId == remoteId }

internal fun MutableList<NavKey>.closeLaunchedTask(
    destination: TaskEditDestination,
    launchedTask: String?,
): Boolean {
    val open = lastOrNull() == destination
    closeEditor(destination)
    return open && destination.remoteId == launchedTask
}
