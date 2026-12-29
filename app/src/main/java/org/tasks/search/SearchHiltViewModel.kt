package org.tasks.search

import dagger.hilt.android.lifecycle.HiltViewModel
import org.tasks.LocalBroadcastManager
import org.tasks.analytics.Firebase
import org.tasks.broadcast.ComposeRefreshBroadcaster
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.data.TaskSaver
import org.tasks.data.dao.DeletionDao
import org.tasks.data.dao.SearchDao
import org.tasks.data.dao.TaskDao
import org.tasks.filters.FilterSearch
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.tasklist.CompletionMessages
import org.tasks.tasklist.HeaderFormatter
import org.tasks.viewmodel.SearchViewModel
import javax.inject.Inject

@HiltViewModel
class SearchHiltViewModel @Inject constructor(
    taskDao: TaskDao,
    taskDeleter: TaskDeleter,
    deletionDao: DeletionDao,
    taskSaver: TaskSaver,
    taskCompleter: TaskCompleter,
    tasksPreferences: TasksPreferences,
    headerFormatter: HeaderFormatter,
    preferences: Preferences,
    composeRefreshBroadcaster: ComposeRefreshBroadcaster,
    localBroadcastManager: LocalBroadcastManager,
    val completionMessages: CompletionMessages,
    searchDao: SearchDao,
    filterSearch: FilterSearch,
    val reporting: Firebase,
) : SearchViewModel(
    taskDao = taskDao,
    taskDeleter = taskDeleter,
    deletionDao = deletionDao,
    taskSaver = taskSaver,
    taskCompleter = taskCompleter,
    tasksPreferences = tasksPreferences,
    headerFormatter = headerFormatter,
    queryPreferences = preferences,
    refreshFlow = composeRefreshBroadcaster.refreshes,
    searchDao = searchDao,
    searchFilters = filterSearch::search,
) {
    val taskCompletions = localBroadcastManager.taskCompletions
    val refreshBroadcaster: RefreshBroadcaster = localBroadcastManager
}
