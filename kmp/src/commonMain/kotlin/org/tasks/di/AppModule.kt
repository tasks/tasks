package org.tasks.di

import androidx.lifecycle.SavedStateHandle
import org.koin.core.module.Module
import org.koin.core.parameter.ParametersHolder
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import org.tasks.PlatformConfiguration
import org.tasks.TaskEditDestination
import org.tasks.ListSettingsRequests
import org.tasks.PaywallRequests
import org.tasks.TaskRequests
import org.tasks.filters.key
import org.tasks.preferences.forFilter
import org.tasks.preferences.QueryPreferences
import org.tasks.auth.SignInHandler
import org.tasks.auth.TasksServerEnvironment
import org.tasks.board.BoardViewModel
import org.tasks.broadcast.RefreshEvents
import org.tasks.compose.accounts.SignInSessionViewModel
import org.tasks.data.NewTaskCreator
import org.tasks.extensions.guarded
import org.tasks.filters.Filter
import org.tasks.filters.FilterSearch
import org.tasks.notifications.CancelReason
import org.tasks.notifications.Notifier
import org.tasks.reminders.ReminderControlSetViewModel
import org.tasks.tags.TagPickerViewModel
import org.tasks.tasklist.HeaderFormatter
import org.tasks.tasklist.headerStrings
import org.tasks.viewmodel.AddAccountViewModel
import org.tasks.viewmodel.AppViewModel
import org.tasks.viewmodel.CaldavAccountSettingsViewModel
import org.tasks.viewmodel.CaldavCalendarSettingsViewModel
import org.tasks.viewmodel.DrawerViewModel
import org.tasks.viewmodel.EtebaseAccountSettingsViewModel
import org.tasks.viewmodel.EtebaseCalendarSettingsViewModel
import org.tasks.viewmodel.FilterPickerViewModel
import org.tasks.viewmodel.GoogleTasksAccountViewModel
import org.tasks.viewmodel.HelpAndFeedbackViewModel
import org.tasks.viewmodel.LocalAccountViewModel
import org.tasks.viewmodel.LocalListSettingsViewModel
import org.tasks.viewmodel.LookAndFeelViewModel
import org.tasks.viewmodel.MainSettingsViewModel
import org.tasks.viewmodel.MicrosoftListSettingsViewModel
import org.tasks.viewmodel.NavigationDrawerViewModel
import org.tasks.viewmodel.NotificationsViewModel
import org.tasks.viewmodel.OpenTaskAccountViewModel
import org.tasks.viewmodel.ProCardViewModel
import org.tasks.viewmodel.ReminderChange
import org.tasks.viewmodel.SearchViewModel
import org.tasks.viewmodel.SortSettingsViewModel
import org.tasks.viewmodel.StripeCheckoutViewModel
import org.tasks.viewmodel.SubscriptionOnboardingViewModel
import org.tasks.viewmodel.TagSettingsViewModel
import org.tasks.viewmodel.TaskDefaultsViewModel
import org.tasks.viewmodel.TaskEditViewModel
import org.tasks.viewmodel.TaskListViewModel
import org.tasks.viewmodel.TasksAccountViewModel

fun ParametersHolder.savedStateHandleOrNull(): SavedStateHandle? =
    runCatching { getOrNull<SavedStateHandle>() }.getOrNull()

val appModule: Module = module {
    single { TaskRequests() }
    single { PaywallRequests() }
    single { ListSettingsRequests() }
    viewModel {
        TaskDefaultsViewModel(
            appPreferences = get(),
            platformConfiguration = get(),
            persistenceScope = get(),
            caldavDao = get(),
            tagDataDao = get(),
            locationDao = get(),
            repeatRuleToString = get(),
        )
    }
    viewModel {
        val notifier = get<Notifier>()
        NotificationsViewModel(
            appPreferences = get(),
            platformConfiguration = get(),
            persistenceScope = get(),
            rescheduleNotifications = { change ->
                if (change == ReminderChange.OFF) {
                    guarded("CommonModule", "Failed to take down notifications", Unit) {
                        notifier.cancelAll(CancelReason.DISABLED)
                    }
                }
                notifier.triggerNotifications()
            },
        )
    }
    viewModel {
        NavigationDrawerViewModel(
            appPreferences = get(),
            refreshBroadcaster = get(),
            persistenceScope = get(),
        )
    }
    viewModel {
        LookAndFeelViewModel(
            appPreferences = get(),
            platformConfiguration = get(),
            refreshBroadcaster = get(),
            persistenceScope = get(),
            filterCodec = get(),
        )
    }
    viewModel { params ->
        TagSettingsViewModel(
            tagDataDao = get(),
            refreshBroadcaster = get(),
            reporting = get(),
            purchaseState = get(),
            tagMetadataSync = get(),
            syncAdapters = get(),
            hasColorWheel = get<PlatformConfiguration>().supportsColorWheel,
            isDark = params.get(),
            tagData = params.get(),
            savedStateHandle = params.savedStateHandleOrNull(),
        )
    }
    viewModel { params ->
        MicrosoftListSettingsViewModel(
            caldavDao = get(),
            taskDeleter = get(),
            reporting = get(),
            clientProvider = get(),
            purchaseState = get(),
            hasColorWheel = get<PlatformConfiguration>().supportsColorWheel,
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
            savedStateHandle = params.savedStateHandleOrNull(),
        )
    }
    viewModel { params ->
        CaldavCalendarSettingsViewModel(
            caldavDao = get(),
            caldavClientProvider = get(),
            principalDao = get(),
            taskDeleter = get(),
            syncAdapters = get(),
            reporting = get(),
            purchaseState = get(),
            hasColorWheel = get<PlatformConfiguration>().supportsColorWheel,
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
            savedStateHandle = params.savedStateHandleOrNull(),
        )
    }
    viewModel { params ->
        EtebaseCalendarSettingsViewModel(
            caldavDao = get(),
            clientProvider = get(),
            taskDeleter = get(),
            reporting = get(),
            purchaseState = get(),
            hasColorWheel = get<PlatformConfiguration>().supportsColorWheel,
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
            savedStateHandle = params.savedStateHandleOrNull(),
        )
    }
    viewModel { StripeCheckoutViewModel(purchases = get(), reporting = get(), background = get()) }
    viewModel {
        ProCardViewModel(
            caldavDao = get(),
            subscriptionProvider = get(),
            tasksPreferences = get(),
            accountDataRepository = get(),
            serverEnvironment = get(),
        )
    }
    viewModel {
        SubscriptionOnboardingViewModel(
            caldavDao = get(),
            tasksPreferences = get(),
            reporting = get(),
        )
    }
    viewModel {
        GoogleTasksAccountViewModel(
            caldavDao = get(),
            taskDeleter = get(),
        )
    }
    viewModel {
        TasksAccountViewModel(
            provider = get(),
            reporting = get(),
            accountDataRepository = get(),
            caldavDao = get(),
            principalDao = get(),
            backgroundWork = get(),
            pushTokenManager = get(),
            taskDeleter = get(),
            tasksPreferences = get(),
            subscriptionProvider = get(),
            caldavUrl = get<org.tasks.auth.TasksServerEnvironment>().caldavUrl,
        )
    }
    viewModel {
        CaldavAccountSettingsViewModel(
            caldavDao = get(),
            caldavClientProvider = get(),
            encryption = get(),
            taskDeleter = get(),
            reporting = get(),
            tagMetadataSync = get(),
            tagMetadataActivation = get(),
        )
    }
    viewModel {
        EtebaseAccountSettingsViewModel(
            caldavDao = get(),
            clientProvider = get(),
            encryption = get(),
            taskDeleter = get(),
            reporting = get(),
        )
    }
    viewModelOf(::AppViewModel)
    viewModelOf(::AddAccountViewModel)
    viewModel {
        SignInSessionViewModel(
            signInHandler = lazy { get<SignInHandler>() },
            purchaseState = get(),
            reporting = get(),
        )
    }
    viewModel {
        DrawerViewModel(
            filterProvider = get(),
            taskDao = get(),
            caldavDao = get(),
            tasksPreferences = get(),
            purchaseState = get(),
            refreshFlow = get<RefreshEvents>().refreshes,
        )
    }
    viewModel { params ->
        FilterPickerViewModel(
            filterProvider = get(),
            caldavDao = get(),
            tasksPreferences = get(),
            purchaseState = get(),
            refreshBroadcaster = get(),
            listsOnly = params.get(),
            refreshFlow = get<RefreshEvents>().refreshes,
        )
    }
    viewModel { params ->
        val boardFilter = params.get<Filter>()
        BoardViewModel(
            filter = boardFilter,
            taskDao = get(),
            taskSaver = get(),
            taskCompleter = get(),
            caldavDao = get(),
            googleTaskDao = get(),
            queryPreferences = get<QueryPreferences>().forFilter(get(), boardFilter.key()),
            refreshBroadcaster = get(),
            purchaseState = get(),
            reporting = get(),
            formatHeaders = get<HeaderFormatter>()::headerStrings,
            refreshFlow = get<RefreshEvents>().refreshes,
        )
    }
    viewModel {
        TaskListViewModel(
            taskDao = get(),
            taskDeleter = get(),
            deletionDao = get(),
            taskSaver = get(),
            taskCompleter = get(),
            tasksPreferences = get(),
            headerFormatter = get(),
            queryPreferences = get(),
            refreshFlow = get<RefreshEvents>().refreshes,
        )
    }
    viewModel {
        SearchViewModel(
            taskDao = get(),
            taskDeleter = get(),
            deletionDao = get(),
            taskSaver = get(),
            taskCompleter = get(),
            tasksPreferences = get(),
            headerFormatter = get(),
            queryPreferences = get(),
            refreshFlow = get<RefreshEvents>().refreshes,
            searchDao = get(),
            searchFilters = get<FilterSearch>()::search,
        )
    }
    viewModel { params ->
        val destination = params.get<TaskEditDestination>()
        val newTaskCreator = NewTaskCreator(get(), get(), get())
        val taskRequests = get<TaskRequests>()
        TaskEditViewModel(
            taskId = destination.taskId,
            remoteId = destination.remoteId,
            isSubtaskDraft = destination.isSubtaskDraft,
            inheritParentStatus = destination.inheritParentStatus,
            taskDao = get(),
            taskSaver = get(),
            caldavDao = get(),
            googleTaskDao = get(),
            taskMover = get(),
            tagDao = get(),
            tagDataDao = get(),
            alarmDao = get(),
            alarmService = get(),
            appPreferences = get(),
            externalScope = get(),
            pendingSaves = get(),
            taskCompleter = get(),
            taskDeleter = get(),
            treeRegistry = get(),
            subtaskWriter = get(),
            createTask = { remoteId ->
                taskRequests.takeDraft(remoteId)
                    ?: newTaskCreator.create(remoteId, destination.listId, destination.tagUuid, destination.title)
            },
            refreshFlow = get<RefreshEvents>().refreshes,
        )
    }
    viewModel { ReminderControlSetViewModel() }
    viewModel {
        TagPickerViewModel(
            tagDataDao = get(),
            syncAdapters = get(),
        )
    }
    viewModel { params ->
        SortSettingsViewModel(
            preferences = get<QueryPreferences>().forFilter(get(), params.values.getOrNull(1) as? String),
            reporting = get(),
            refreshBroadcaster = get(),
            source = params.values.getOrNull(0) as? String,
        )
    }
    viewModel {
        MainSettingsViewModel(
            platformConfiguration = get(),
        )
    }
    viewModel {
        HelpAndFeedbackViewModel(
            reporting = get(),
            tasksPreferences = get(),
            platformConfiguration = get(),
            purchaseState = get(),
        )
    }
    viewModel {
        LocalAccountViewModel(
            caldavDao = get(),
            taskDeleter = get(),
            backgroundWork = get(),
            purchaseState = get(),
        )
    }
    viewModel {
        OpenTaskAccountViewModel(
            caldavDao = get(),
        )
    }
    viewModel { params ->
        LocalListSettingsViewModel(
            caldavDao = get(),
            taskDeleter = get(),
            reporting = get(),
            appPreferences = get(),
            purchaseState = get(),
            hasColorWheel = get<PlatformConfiguration>().supportsColorWheel,
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
            savedStateHandle = params.savedStateHandleOrNull(),
        )
    }
}
