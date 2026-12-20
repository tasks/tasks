package org.tasks.board

import org.tasks.analytics.Reporting
import android.content.Context
import android.text.format.DateFormat
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.service.TaskCreator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import org.tasks.TaskEditDestination
import org.tasks.billing.PurchaseState
import org.tasks.broadcast.ComposeRefreshBroadcaster
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.compose.edit.TaskEditDependencies
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.SubtaskTreeWriter
import org.tasks.data.TaskMover
import org.tasks.data.TaskSaver
import org.tasks.data.dao.AlarmDao
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.GoogleTaskDao
import org.tasks.data.dao.TagDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Task
import org.tasks.filters.Filter
import org.tasks.filters.key
import org.tasks.injection.ApplicationScope
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.FilterPreferences
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.repeats.RepeatRuleToString
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.sync.SyncAdapters
import org.tasks.tags.TagPickerViewModel
import org.tasks.tasklist.HeaderFormatter
import org.tasks.tasklist.headerStrings
import org.tasks.viewmodel.PendingTaskSaves
import org.tasks.viewmodel.TaskEditViewModel

fun interface BoardViewModelFactory {
    fun create(filter: Filter): BoardViewModel
}

fun interface BoardEditViewModelFactory {
    fun create(destination: TaskEditDestination, filter: Filter, draft: Task?): TaskEditViewModel
}

@Module
@InstallIn(SingletonComponent::class)
object BoardModule {
    @Provides
    fun providesBoardViewModelFactory(
        preferences: Preferences,
        tasksPreferences: TasksPreferences,
        taskDao: TaskDao,
        taskSaver: TaskSaver,
        taskCompleter: TaskCompleter,
        caldavDao: CaldavDao,
        googleTaskDao: GoogleTaskDao,
        refreshBroadcaster: RefreshBroadcaster,
        purchaseState: PurchaseState,
        reporting: Reporting,
        composeRefreshBroadcaster: ComposeRefreshBroadcaster,
        headerFormatter: HeaderFormatter,
    ) = BoardViewModelFactory { filter ->
        BoardViewModel(
            filter = filter,
            taskDao = taskDao,
            taskSaver = taskSaver,
            taskCompleter = taskCompleter,
            caldavDao = caldavDao,
            googleTaskDao = googleTaskDao,
            queryPreferences = if (preferences.isPerListSortEnabled) {
                FilterPreferences(preferences, tasksPreferences, filter.key())
            } else {
                preferences
            },
            refreshBroadcaster = refreshBroadcaster,
            purchaseState = purchaseState,
            reporting = reporting,
            formatHeaders = headerFormatter::headerStrings,
            refreshFlow = composeRefreshBroadcaster.refreshes,
        )
    }

    @Provides
    fun providesBoardEditViewModelFactory(
        taskDao: TaskDao,
        taskSaver: TaskSaver,
        caldavDao: CaldavDao,
        googleTaskDao: GoogleTaskDao,
        taskMover: TaskMover,
        tagDao: TagDao,
        tagDataDao: TagDataDao,
        alarmDao: AlarmDao,
        alarmService: AlarmService,
        appPreferences: AppPreferences,
        @ApplicationScope applicationScope: CoroutineScope,
        pendingSaves: PendingTaskSaves,
        taskCompleter: TaskCompleter,
        taskDeleter: TaskDeleter,
        treeRegistry: SubtaskTreeRegistry,
        subtaskWriter: SubtaskTreeWriter,
        composeRefreshBroadcaster: ComposeRefreshBroadcaster,
        taskCreator: TaskCreator,
    ) = BoardEditViewModelFactory { destination, filter, draft ->
        TaskEditViewModel(
            taskId = destination.taskId,
            remoteId = destination.remoteId,
            isSubtaskDraft = destination.isSubtaskDraft,
            inheritParentStatus = destination.inheritParentStatus,
            taskDao = taskDao,
            taskSaver = taskSaver,
            caldavDao = caldavDao,
            googleTaskDao = googleTaskDao,
            taskMover = taskMover,
            tagDao = tagDao,
            tagDataDao = tagDataDao,
            alarmDao = alarmDao,
            alarmService = alarmService,
            appPreferences = appPreferences,
            externalScope = applicationScope,
            pendingSaves = pendingSaves,
            taskCompleter = taskCompleter,
            taskDeleter = taskDeleter,
            treeRegistry = treeRegistry,
            subtaskWriter = subtaskWriter,
            refreshFlow = composeRefreshBroadcaster.refreshes,
            createTask = { remoteId ->
                (draft ?: taskCreator.createWithValues(filter, "")).apply { this.remoteId = remoteId }
            },
        )
    }

    @Provides
    fun providesTaskEditDependencies(
        @ApplicationContext context: Context,
        repeatRuleToString: RepeatRuleToString,
        tagDataDao: TagDataDao,
        syncAdapters: SyncAdapters,
    ) = TaskEditDependencies(
        repeatRuleToString = repeatRuleToString,
        createTagPickerViewModel = { TagPickerViewModel(tagDataDao, syncAdapters) },
        is24HourFormat = DateFormat.is24HourFormat(context),
    )
}
