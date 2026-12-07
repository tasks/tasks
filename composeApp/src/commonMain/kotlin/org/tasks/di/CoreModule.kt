package org.tasks.di

import com.todoroo.astrid.alarms.AlarmCalculator
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.todoroo.astrid.timers.TimerPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.binds
import org.koin.dsl.module
import org.tasks.TaskEditDestination
import org.tasks.analytics.Reporting
import org.tasks.analytics.logCloudOnboarding
import org.tasks.audio.SoundPlayer
import org.tasks.auth.NativeAuthorizer
import org.tasks.auth.OAuthProvider
import org.tasks.auth.PurchaseClaim
import org.tasks.auth.PurchaseClaims
import org.tasks.auth.SignInHandler
import org.tasks.auth.TasksOAuthSignIn
import org.tasks.auth.TasksOrgAccountSignInHandler
import org.tasks.auth.TasksServerEnvironment
import org.tasks.billing.AppStorePurchases
import org.tasks.billing.DesktopLinkClient
import org.tasks.billing.DesktopLinkClientImpl
import org.tasks.billing.EntitlementProvider
import org.tasks.billing.GitHubSponsorClient
import org.tasks.billing.GitHubSponsorOAuthClient
import org.tasks.billing.GitHubSponsorVerifier
import org.tasks.billing.PaymentRequiredClaim
import org.tasks.billing.PaymentRequiredClaims
import org.tasks.billing.PurchaseEntitlement
import org.tasks.billing.StripeCheckouts
import org.tasks.billing.StripeClient
import org.tasks.billing.StripeClientImpl
import org.tasks.billing.StripePurchases
import org.tasks.billing.tasksSessionAuthorization
import org.tasks.board.BoardViewModel
import org.tasks.broadcast.ComposeRefreshBroadcaster
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.caldav.CaldavSynchronizer
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.caldav.iCalendar
import org.tasks.caldav.metadata.TagMetadataActivation
import org.tasks.caldav.metadata.TagMetadataEditor
import org.tasks.caldav.metadata.TagMetadataSync
import org.tasks.calendars.CalendarHelper
import org.tasks.compose.accounts.SignInSessionViewModel
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.data.MergedGeofence
import org.tasks.data.NewTaskCreator
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.SubtaskTreeWriter
import org.tasks.data.TaskMover
import org.tasks.data.TaskSaver
import org.tasks.data.db.Database
import org.tasks.data.entity.Alarm
import org.tasks.data.entity.Place
import org.tasks.data.getOrCreateDefaultListFilter
import org.tasks.extensions.guarded
import org.tasks.fcm.FcmTokenProvider
import org.tasks.fcm.PushTokenManager
import org.tasks.filters.CaldavListCache
import org.tasks.filters.Filter
import org.tasks.filters.FilterPreferenceCodec
import org.tasks.filters.FilterProvider
import org.tasks.googleapis.DefaultListProvider
import org.tasks.jobs.RefreshScheduler
import org.tasks.location.Geocoder
import org.tasks.location.LocationService
import org.tasks.location.MapPosition
import org.tasks.notifications.CancelReason
import org.tasks.notifications.Notifier
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.DEFAULT_ALARMS_JSON
import org.tasks.preferences.DataStoreQueryPreferences
import org.tasks.preferences.DatePickerPreferences
import org.tasks.preferences.DrawerSettings
import org.tasks.preferences.InstallId
import org.tasks.preferences.LookAndFeelSettings
import org.tasks.preferences.NotificationSettings
import org.tasks.preferences.PreferencesSnapshot
import org.tasks.preferences.QueryPreferences
import org.tasks.preferences.TaskDefaultSettings
import org.tasks.preferences.TasksPreferences
import org.tasks.preferences.adjustForQuietHours
import org.tasks.preferences.isCurrentlyQuietHours
import org.tasks.preferences.toAlarmJson
import org.tasks.preferences.toAlarms
import org.tasks.reminders.Random
import org.tasks.reminders.ReminderControlSetViewModel
import org.tasks.repeats.RepeatRuleToString
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.service.TaskMigrator
import org.tasks.service.UpgradeState
import org.tasks.sync.SyncAdapters
import org.tasks.sync.SyncSource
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
import org.tasks.viewmodel.PendingTaskSaves
import org.tasks.viewmodel.ProCardViewModel
import org.tasks.viewmodel.ReminderChange
import org.tasks.viewmodel.SortSettingsViewModel
import org.tasks.viewmodel.StripeCheckoutViewModel
import org.tasks.viewmodel.SubscriptionOnboardingViewModel
import org.tasks.viewmodel.TagSettingsViewModel
import org.tasks.viewmodel.TaskDefaultsViewModel
import org.tasks.viewmodel.TaskEditViewModel
import org.tasks.viewmodel.TaskListViewModel
import org.tasks.data.NewListAccounts
import org.tasks.data.TasksNewListAccounts
import org.tasks.viewmodel.TasksAccountViewModel

internal class DefaultAppPreferences(
    private val tasksPreferences: TasksPreferences,
) : AppPreferences {
    private val notificationRead = NotificationReadDelegate(tasksPreferences)
    private val notificationWrite = NotificationWriteDelegate(tasksPreferences)
    private val taskDefaultsRead = TaskDefaultsReadDelegate(tasksPreferences)
    private val taskDefaultsWrite = TaskDefaultsWriteDelegate(tasksPreferences)
    private val taskRecurrenceWrite = TaskRecurrenceWriteDelegate(tasksPreferences)
    private val lookAndFeelPrefs = LookAndFeelPreferencesDelegate(tasksPreferences)
    private val drawerPrefs = DrawerPreferencesDelegate(tasksPreferences)
    private val datePickerPrefs = DatePickerPreferencesDelegate(tasksPreferences)

    override suspend fun getInstallVersion() = tasksPreferences.get(TasksPreferences.installVersion, 0)

    override suspend fun setInstallVersion(value: Int) = tasksPreferences.set(TasksPreferences.installVersion, value)

    override suspend fun getInstallDate() = tasksPreferences.get(TasksPreferences.installDate, 0L)

    override suspend fun setInstallDate(value: Long) = tasksPreferences.set(TasksPreferences.installDate, value)

    override suspend fun getDeviceInstallVersion() = tasksPreferences.get(TasksPreferences.deviceInstallVersion, 0)

    override suspend fun setDeviceInstallVersion(value: Int) =
        tasksPreferences.set(TasksPreferences.deviceInstallVersion, value)

    override suspend fun isDefaultDueTimeEnabled() = notificationRead.isDefaultDueTimeEnabled()

    override suspend fun defaultLocationReminder() = taskDefaultsRead.defaultLocationReminder()

    override suspend fun defaultAlarms() = taskDefaultsRead.defaultAlarms()

    override suspend fun defaultRingMode() = taskDefaultsRead.defaultRingMode()

    override suspend fun defaultDueTime() = notificationRead.defaultDueTime()

    override suspend fun defaultPriority() = taskDefaultsRead.defaultPriority()

    override suspend fun locationUpdateIntervalMinutes() = taskDefaultsRead.locationUpdateIntervalMinutes()

    override suspend fun addTasksToTop() = taskDefaultsRead.addTasksToTop()

    override suspend fun taskDefaults() = taskDefaultsRead.taskDefaults()

    override suspend fun setAddTasksToTop(value: Boolean) = taskDefaultsWrite.setAddTasksToTop(value)

    override suspend fun setDefaultList(value: String?) = taskDefaultsWrite.setDefaultList(value)

    override suspend fun setDefaultTags(value: List<String>) = taskDefaultsWrite.setDefaultTags(value)

    override suspend fun setDefaultPriority(value: Int) = taskDefaultsWrite.setDefaultPriority(value)

    override suspend fun setDefaultHideUntil(value: Int) = taskDefaultsWrite.setDefaultHideUntil(value)

    override suspend fun setDefaultDueDate(value: Int) = taskDefaultsWrite.setDefaultDueDate(value)

    override suspend fun setDefaultCalendar(value: String?) = taskDefaultsWrite.setDefaultCalendar(value)

    override suspend fun setDefaultRecurrence(value: String?) = taskRecurrenceWrite.setDefaultRecurrence(value)

    override suspend fun setDefaultRecurrenceFrom(value: Int) = taskRecurrenceWrite.setDefaultRecurrenceFrom(value)

    override suspend fun setDefaultAlarms(value: List<Alarm>) = taskDefaultsWrite.setDefaultAlarms(value)

    override suspend fun setDefaultRingMode(value: Int) = taskDefaultsWrite.setDefaultRingMode(value)

    override suspend fun setDefaultLocation(value: String?) = taskDefaultsWrite.setDefaultLocation(value)

    override suspend fun setDefaultLocationReminder(value: Int) = taskDefaultsWrite.setDefaultLocationReminder(value)

    override suspend fun setLocationUpdateIntervalMinutes(value: Int) = taskDefaultsWrite.setLocationUpdateIntervalMinutes(value)

    override suspend fun isCurrentlyQuietHours() = notificationRead.isCurrentlyQuietHours()

    override suspend fun adjustForQuietHours(time: Long) = notificationRead.adjustForQuietHours(time)

    override suspend fun drawerSettings() = drawerPrefs.drawerSettings()

    override suspend fun setFiltersEnabled(value: Boolean) = drawerPrefs.setFiltersEnabled(value)

    override suspend fun setTodayFilter(value: Boolean) = drawerPrefs.setTodayFilter(value)

    override suspend fun setRecentlyModifiedFilter(value: Boolean) = drawerPrefs.setRecentlyModifiedFilter(value)

    override suspend fun setTagsEnabled(value: Boolean) = drawerPrefs.setTagsEnabled(value)

    override suspend fun setHideUnusedTags(value: Boolean) = drawerPrefs.setHideUnusedTags(value)

    override suspend fun setPlacesEnabled(value: Boolean) = drawerPrefs.setPlacesEnabled(value)

    override suspend fun setHideUnusedPlaces(value: Boolean) = drawerPrefs.setHideUnusedPlaces(value)

    override suspend fun lookAndFeelSettings() = lookAndFeelPrefs.lookAndFeelSettings()

    override suspend fun setTheme(value: Int) = lookAndFeelPrefs.setTheme(value)

    override suspend fun setThemeColor(value: Int) = lookAndFeelPrefs.setThemeColor(value)

    override suspend fun setDynamicColor(value: Boolean) = lookAndFeelPrefs.setDynamicColor(value)

    override suspend fun setMarkdown(value: Boolean) = lookAndFeelPrefs.setMarkdown(value)

    override suspend fun setOpenLastViewedList(value: Boolean) = lookAndFeelPrefs.setOpenLastViewedList(value)

    override suspend fun setDefaultOpenFilter(value: String?) = lookAndFeelPrefs.setDefaultOpenFilter(value)

    override suspend fun setLanguageTag(value: String?) = lookAndFeelPrefs.setLanguageTag(value)

    override suspend fun notificationSettings() = notificationRead.notificationSettings()

    override suspend fun setNotificationsEnabled(value: Boolean) = notificationWrite.setNotificationsEnabled(value)

    override suspend fun setPersistentNotifications(value: Boolean) = notificationWrite.setPersistentNotifications(value)

    override suspend fun setWearableNotifications(value: Boolean) = notificationWrite.setWearableNotifications(value)

    override suspend fun setBundleNotifications(value: Boolean) = notificationWrite.setBundleNotifications(value)

    override suspend fun setVoiceReminders(value: Boolean) = notificationWrite.setVoiceReminders(value)

    override suspend fun setSwipeToSnoozeEnabled(value: Boolean) = notificationWrite.setSwipeToSnoozeEnabled(value)

    override suspend fun setSwipeToSnoozeMinutes(value: Int) = notificationWrite.setSwipeToSnoozeMinutes(value)

    override suspend fun setDefaultRemindersEnabled(value: Boolean) = notificationWrite.setDefaultRemindersEnabled(value)

    override suspend fun setDefaultReminderTime(value: Int) = notificationWrite.setDefaultReminderTime(value)

    override suspend fun setQuietHoursEnabled(value: Boolean) = notificationWrite.setQuietHoursEnabled(value)

    override suspend fun setQuietHoursStart(value: Int) = notificationWrite.setQuietHoursStart(value)

    override suspend fun setQuietHoursEnd(value: Int) = notificationWrite.setQuietHoursEnd(value)

    override suspend fun datePickerPreferences() = datePickerPrefs.datePickerPreferences()

    override suspend fun setDatePickerInputMode(value: Boolean) = datePickerPrefs.setDatePickerInputMode(value)

    override suspend fun setTimePickerInputMode(value: Boolean) = datePickerPrefs.setTimePickerInputMode(value)
}

internal class NotificationReadDelegate(
    private val tasksPreferences: TasksPreferences,
) {
    suspend fun isDefaultDueTimeEnabled() =
        tasksPreferences.get(
            TasksPreferences.defaultRemindersEnabled,
            notificationDefaults.defaultRemindersEnabled,
        )

    suspend fun defaultDueTime() =
        tasksPreferences.get(
            TasksPreferences.defaultReminderTime,
            notificationDefaults.defaultReminderTime,
        )

    suspend fun isCurrentlyQuietHours() = tasksPreferences.snapshot().notificationSettings().isCurrentlyQuietHours()

    suspend fun adjustForQuietHours(time: Long) =
        tasksPreferences.snapshot().notificationSettings().adjustForQuietHours(time)

    suspend fun notificationSettings() = tasksPreferences.snapshot().notificationSettings()
}

internal class NotificationWriteDelegate(
    private val tasksPreferences: TasksPreferences,
) {
    suspend fun setNotificationsEnabled(value: Boolean) =
        tasksPreferences.set(TasksPreferences.notificationsEnabled, value)

    suspend fun setPersistentNotifications(value: Boolean) =
        tasksPreferences.set(TasksPreferences.persistentNotifications, value)

    suspend fun setWearableNotifications(value: Boolean) =
        tasksPreferences.set(TasksPreferences.wearableNotifications, value)

    suspend fun setBundleNotifications(value: Boolean) =
        tasksPreferences.set(TasksPreferences.bundleNotifications, value)

    suspend fun setVoiceReminders(value: Boolean) = tasksPreferences.set(TasksPreferences.voiceReminders, value)

    suspend fun setSwipeToSnoozeEnabled(value: Boolean) =
        tasksPreferences.set(TasksPreferences.swipeToSnoozeEnabled, value)

    suspend fun setSwipeToSnoozeMinutes(value: Int) =
        tasksPreferences.set(TasksPreferences.swipeToSnoozeMinutes, value)

    suspend fun setDefaultRemindersEnabled(value: Boolean) =
        tasksPreferences.set(TasksPreferences.defaultRemindersEnabled, value)

    suspend fun setDefaultReminderTime(value: Int) = tasksPreferences.set(TasksPreferences.defaultReminderTime, value)

    suspend fun setQuietHoursEnabled(value: Boolean) = tasksPreferences.set(TasksPreferences.quietHoursEnabled, value)

    suspend fun setQuietHoursStart(value: Int) = tasksPreferences.set(TasksPreferences.quietHoursStart, value)

    suspend fun setQuietHoursEnd(value: Int) = tasksPreferences.set(TasksPreferences.quietHoursEnd, value)
}

internal class TaskDefaultsReadDelegate(
    private val tasksPreferences: TasksPreferences,
) {
    suspend fun defaultLocationReminder() =
        tasksPreferences.get(
            TasksPreferences.defaultLocationReminder,
            taskSettingDefaults.defaultLocationReminder,
        )

    suspend fun defaultAlarms() =
        tasksPreferences
            .get(TasksPreferences.defaultAlarms, DEFAULT_ALARMS_JSON)
            .toAlarms()

    suspend fun defaultRingMode() =
        tasksPreferences.get(TasksPreferences.defaultRingMode, taskSettingDefaults.defaultRingMode)

    suspend fun defaultPriority() =
        tasksPreferences.get(
            TasksPreferences.defaultPriority,
            taskSettingDefaults.defaultPriority,
        )

    suspend fun locationUpdateIntervalMinutes() =
        tasksPreferences.get(
            TasksPreferences.locationUpdateInterval,
            taskSettingDefaults.locationUpdateIntervalMinutes,
        )

    suspend fun addTasksToTop() =
        tasksPreferences.get(TasksPreferences.addTasksToTop, taskSettingDefaults.addTasksToTop)

    suspend fun taskDefaults(): TaskDefaultSettings {
        val prefs = tasksPreferences.snapshot()
        return TaskDefaultSettings(
            addTasksToTop =
                prefs.get(
                    TasksPreferences.addTasksToTop,
                    taskSettingDefaults.addTasksToTop,
                ),
            defaultList = prefs.get(TasksPreferences.defaultList, "").orNull(),
            defaultTags =
                prefs
                    .get(TasksPreferences.defaultTags, "")
                    .split(",")
                    .filter { it.isNotBlank() },
            defaultPriority =
                prefs.get(
                    TasksPreferences.defaultPriority,
                    taskSettingDefaults.defaultPriority,
                ),
            defaultHideUntil =
                prefs.get(
                    TasksPreferences.defaultHideUntil,
                    taskSettingDefaults.defaultHideUntil,
                ),
            defaultDueDate =
                prefs.get(
                    TasksPreferences.defaultDueDate,
                    taskSettingDefaults.defaultDueDate,
                ),
            defaultCalendar = prefs.get(TasksPreferences.defaultCalendar, "").orNull(),
            defaultRecurrence = prefs.get(TasksPreferences.defaultRecurrence, "").orNull(),
            defaultRecurrenceFrom =
                prefs.get(
                    TasksPreferences.defaultRecurrenceFrom,
                    taskSettingDefaults.defaultRecurrenceFrom,
                ),
            defaultAlarms =
                prefs
                    .get(TasksPreferences.defaultAlarms, DEFAULT_ALARMS_JSON)
                    .toAlarms(),
            defaultRingMode =
                prefs.get(
                    TasksPreferences.defaultRingMode,
                    taskSettingDefaults.defaultRingMode,
                ),
            defaultLocation = prefs.get(TasksPreferences.defaultLocation, "").orNull(),
            defaultLocationReminder =
                prefs.get(
                    TasksPreferences.defaultLocationReminder,
                    taskSettingDefaults.defaultLocationReminder,
                ),
            locationUpdateIntervalMinutes =
                prefs.get(
                    TasksPreferences.locationUpdateInterval,
                    taskSettingDefaults.locationUpdateIntervalMinutes,
                ),
        )
    }
}

internal class TaskDefaultsWriteDelegate(
    private val tasksPreferences: TasksPreferences,
) {
    suspend fun setAddTasksToTop(value: Boolean) = tasksPreferences.set(TasksPreferences.addTasksToTop, value)

    suspend fun setDefaultList(value: String?) = tasksPreferences.set(TasksPreferences.defaultList, value.orEmpty())

    suspend fun setDefaultTags(value: List<String>) = tasksPreferences.set(TasksPreferences.defaultTags, value.joinToString(","))

    suspend fun setDefaultPriority(value: Int) = tasksPreferences.set(TasksPreferences.defaultPriority, value)

    suspend fun setDefaultHideUntil(value: Int) = tasksPreferences.set(TasksPreferences.defaultHideUntil, value)

    suspend fun setDefaultDueDate(value: Int) = tasksPreferences.set(TasksPreferences.defaultDueDate, value)

    suspend fun setDefaultCalendar(value: String?) = tasksPreferences.set(TasksPreferences.defaultCalendar, value.orEmpty())

    suspend fun setDefaultAlarms(value: List<Alarm>) = tasksPreferences.set(TasksPreferences.defaultAlarms, value.toAlarmJson())

    suspend fun setDefaultRingMode(value: Int) = tasksPreferences.set(TasksPreferences.defaultRingMode, value)

    suspend fun setDefaultLocation(value: String?) = tasksPreferences.set(TasksPreferences.defaultLocation, value.orEmpty())

    suspend fun setDefaultLocationReminder(value: Int) = tasksPreferences.set(TasksPreferences.defaultLocationReminder, value)

    suspend fun setLocationUpdateIntervalMinutes(value: Int) = tasksPreferences.set(TasksPreferences.locationUpdateInterval, value)
}

internal class TaskRecurrenceWriteDelegate(
    private val tasksPreferences: TasksPreferences,
) {
    suspend fun setDefaultRecurrence(value: String?) = tasksPreferences.set(TasksPreferences.defaultRecurrence, value.orEmpty())

    suspend fun setDefaultRecurrenceFrom(value: Int) = tasksPreferences.set(TasksPreferences.defaultRecurrenceFrom, value)
}

internal class LookAndFeelPreferencesDelegate(
    private val tasksPreferences: TasksPreferences,
) {
    suspend fun lookAndFeelSettings() = tasksPreferences.snapshot().lookAndFeelSettings()

    suspend fun setTheme(value: Int) = tasksPreferences.set(TasksPreferences.theme, value)

    suspend fun setThemeColor(value: Int) = tasksPreferences.set(TasksPreferences.themeColor, value)

    suspend fun setDynamicColor(value: Boolean) = tasksPreferences.set(TasksPreferences.dynamicColor, value)

    suspend fun setMarkdown(value: Boolean) = tasksPreferences.set(TasksPreferences.markdown, value)

    suspend fun setOpenLastViewedList(value: Boolean) = tasksPreferences.set(TasksPreferences.openLastViewedList, value)

    suspend fun setDefaultOpenFilter(value: String?) = tasksPreferences.set(TasksPreferences.defaultOpenFilter, value.orEmpty())

    suspend fun setLanguageTag(value: String?) = tasksPreferences.set(TasksPreferences.languageTag, value.orEmpty())
}

internal class DrawerPreferencesDelegate(
    private val tasksPreferences: TasksPreferences,
) {
    suspend fun drawerSettings() = tasksPreferences.snapshot().drawerSettings()

    suspend fun setFiltersEnabled(value: Boolean) = tasksPreferences.set(TasksPreferences.filtersEnabled, value)

    suspend fun setTodayFilter(value: Boolean) = tasksPreferences.set(TasksPreferences.showTodayFilter, value)

    suspend fun setRecentlyModifiedFilter(value: Boolean) =
        tasksPreferences.set(TasksPreferences.showRecentlyModifiedFilter, value)

    suspend fun setTagsEnabled(value: Boolean) = tasksPreferences.set(TasksPreferences.tagsEnabled, value)

    suspend fun setHideUnusedTags(value: Boolean) = tasksPreferences.set(TasksPreferences.tagsHideUnused, value)

    suspend fun setPlacesEnabled(value: Boolean) = tasksPreferences.set(TasksPreferences.placesEnabled, value)

    suspend fun setHideUnusedPlaces(value: Boolean) = tasksPreferences.set(TasksPreferences.placesHideUnused, value)
}

internal class DatePickerPreferencesDelegate(
    private val tasksPreferences: TasksPreferences,
) {
    suspend fun datePickerPreferences() =
        DatePickerPreferences(
            datePickerInputMode = tasksPreferences.get(TasksPreferences.datePickerInputMode, false),
            timePickerInputMode = tasksPreferences.get(TasksPreferences.timePickerInputMode, false),
        )

    suspend fun setDatePickerInputMode(value: Boolean) =
        tasksPreferences.set(TasksPreferences.datePickerInputMode, value)

    suspend fun setTimePickerInputMode(value: Boolean) =
        tasksPreferences.set(TasksPreferences.timePickerInputMode, value)
}

val coreModule: Module =
    module {
        single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
        single { UpgradeState() }
        single { PendingTaskSaves(get()) }
        single { org.tasks.TaskRequests() }
        single { Json { ignoreUnknownKeys = true } }
        single { get<Database>().caldavDao() }
        single { get<Database>().taskDao() }
        single { get<Database>().tagDataDao() }
        single { get<Database>().tagDao() }
        single { get<Database>().alarmDao() }
        single { get<Database>().locationDao() }
        single { get<Database>().filterDao() }
        single { get<Database>().notificationDao() }
        single { get<Database>().googleTaskDao() }
        single { get<Database>().deletionDao() }
        single { get<Database>().contentProviderDao() }
        single { get<Database>().upgraderDao() }
        single { get<Database>().principalDao() }
        single { get<Database>().completionDao() }
        single { get<Database>().userActivityDao() }
        single { get<Database>().taskAttachmentDao() }
        single { get<Database>().taskListMetadataDao() }
        single { get<Database>().dirtyDao() }
        single { ComposeRefreshBroadcaster() }
        factory<RefreshBroadcaster> { get<ComposeRefreshBroadcaster>() }
        factory<LocationService> {
            object : LocationService {
                override val locationDao = get<org.tasks.data.dao.LocationDao>()
                override val appPreferences = get<AppPreferences>()

                override suspend fun currentLocation(): MapPosition? = null

                override fun addGeofences(geofence: MergedGeofence) {}

                override fun removeGeofences(place: Place) {}
            }
        }
        factory<Geocoder> {
            object : Geocoder {
                override suspend fun reverseGeocode(mapPosition: MapPosition): Place? = null
            }
        }
        factory<AppPreferences> {
            DefaultAppPreferences(get<TasksPreferences>())
        }
        factory<CalendarHelper> { object : CalendarHelper {} }
        factory<SoundPlayer> { object : SoundPlayer {} }
        factory<org.tasks.compose.drawer.DrawerConfiguration> {
            val tasksPreferences = get<TasksPreferences>()
            object : org.tasks.compose.drawer.DrawerConfiguration {
                override val canCreateFilters: Boolean get() = false
                override val canCreateTags: Boolean get() = true
                override val canCreatePlaces: Boolean get() = false
                override val filtersEnabled: Boolean
                    get() = runBlocking { tasksPreferences.get(TasksPreferences.filtersEnabled, true) }
                override val todayFilter: Boolean
                    get() = runBlocking { tasksPreferences.get(TasksPreferences.showTodayFilter, true) }
                override val recentlyModifiedFilter: Boolean
                    get() = runBlocking { tasksPreferences.get(TasksPreferences.showRecentlyModifiedFilter, true) }
                override val tagsEnabled: Boolean
                    get() = runBlocking { tasksPreferences.get(TasksPreferences.tagsEnabled, true) }
                override val hideUnusedTags: Boolean
                    get() = runBlocking { tasksPreferences.get(TasksPreferences.tagsHideUnused, false) }
                override val placesEnabled: Boolean
                    get() = runBlocking { tasksPreferences.get(TasksPreferences.placesEnabled, true) }
                override val hideUnusedPlaces: Boolean
                    get() = runBlocking { tasksPreferences.get(TasksPreferences.placesHideUnused, false) }
            }
        }
        single<org.tasks.billing.PurchaseState> {
            val caldavDao = get<org.tasks.data.dao.CaldavDao>()
            val subscriptionProvider = get<org.tasks.billing.SubscriptionProvider>()
            val _hasTasksAccount = MutableStateFlow(false)
            val _hasSubscription = MutableStateFlow(false)
            val _hasTasksSubscription = MutableStateFlow(false)
            get<CoroutineScope>().launch {
                caldavDao
                    .watchAccounts()
                    .collect { accounts ->
                        _hasTasksAccount.value = accounts.any { it.isTasksOrg }
                    }
            }
            get<CoroutineScope>().launch {
                subscriptionProvider.subscription.collect { sub ->
                    _hasSubscription.value = sub != null
                    _hasTasksSubscription.value = sub?.isTasksSubscription == true
                }
            }
            object : org.tasks.billing.PurchaseState {
                override val hasTasksAccount: Boolean get() = _hasTasksAccount.value
                override val hasPro: Boolean get() = hasTasksAccount || _hasSubscription.value
                override val hasTasksSubscription: Boolean
                    get() = _hasTasksSubscription.value || hasTasksAccount
            }
        }
        single {
            RefreshScheduler(
                nextRefresh = { get<org.tasks.data.dao.TaskDao>().nextRefresh(it) },
                refresh = { get<RefreshBroadcaster>().broadcastRefresh() },
            )
        }
        single { SyncAdapters(get(), get(), get(), { false }, get(), get(), Dispatchers.IO) }
        factory { AlarmCalculator(Random()) }
        factoryOf(::AlarmService)
        factory { RepeatTaskHelper(get(), get(), get()) }
        factory { TaskCompleter(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        factoryOf(::TimerPlugin)
        factoryOf(::TaskDeleter)
        factoryOf(::TaskSaver)
        factoryOf(::TaskMover)
        factoryOf(::SubtaskTreeWriter)
        single { SubtaskTreeRegistry() }
        factory<DefaultListProvider> {
            val caldavDao = get<org.tasks.data.dao.CaldavDao>()
            val tasksPreferences = get<TasksPreferences>()
            object : DefaultListProvider {
                override suspend fun getDefaultList(): org.tasks.filters.CaldavFilter =
                    caldavDao.getOrCreateDefaultListFilter(
                        tasksPreferences.get(TasksPreferences.defaultList, "").orNull(),
                    )

                override suspend fun clearDefaultList() {
                    tasksPreferences.set(TasksPreferences.defaultList, "")
                }
            }
        }
        factory { FilterProvider(get(), get(), get(), get(), get(), get(), get(), get()) }
        singleOf(::CaldavListCache)
        singleOf(::HeaderFormatter)
        singleOf(::ChipDataProvider)
        single { RepeatRuleToString(crashReporting = get<Reporting>()) }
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
                isDark = params.get(),
                tagData = params.get(),
            )
        }
        viewModel { params ->
            MicrosoftListSettingsViewModel(
                caldavDao = get(),
                taskDeleter = get(),
                reporting = get(),
                clientProvider = get(),
                purchaseState = get(),
                isDark = params.get(),
                account = params.get(),
                calendar = params.get(),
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
                isDark = params.get(),
                account = params.get(),
                calendar = params.get(),
            )
        }
        viewModel { params ->
            EtebaseCalendarSettingsViewModel(
                caldavDao = get(),
                clientProvider = get(),
                taskDeleter = get(),
                reporting = get(),
                purchaseState = get(),
                isDark = params.get(),
                account = params.get(),
                calendar = params.get(),
            )
        }
        singleOf(::TasksServerEnvironment)
        single { InstallId(get()) }
        single { TasksAccountDataRepository(getOrNull(), get(), get()) }
        single<DesktopLinkClient> {
            val serverEnvironment = get<TasksServerEnvironment>()
            val purchaseEntitlement = get<PurchaseEntitlement>()
            DesktopLinkClientImpl(
                httpClientFactory = get(),
                caldavUrl = { serverEnvironment.caldavUrl },
                json = get(),
                storeEntitlement = { jwt, refreshToken, sku, formattedPrice ->
                    purchaseEntitlement.storeEntitlement(
                        jwt = jwt,
                        refreshToken = refreshToken,
                        sku = sku,
                        formattedPrice = formattedPrice,
                        provider = EntitlementProvider.PLAY,
                    )
                },
            )
        }
        single {
            GitHubSponsorVerifier(
                httpClientFactory = get(),
                serverEnvironment = get(),
                purchaseEntitlement = get(),
                json = get(),
                installId = { get<InstallId>().get() },
            )
        }
        single<GitHubSponsorClient> {
            GitHubSponsorOAuthClient(
                verify = get<GitHubSponsorVerifier>()::verify,
                redirect = get(),
            )
        }
        single {
            TasksOAuthSignIn(
                caldavDao = get(),
                encryption = get(),
                serverEnvironment = get(),
                clientFactory = get(),
                purchaseClaim =
                    PurchaseClaims(
                        listOfNotNull(get<PurchaseClaim>(), getOrNull<AppStorePurchases>()),
                    ),
                pushTokenManager = get(),
                analytics = get<Reporting>(),
                oauthClient = get(SignInOAuthClient),
                redirect = get(),
                nativeAuthorizers = getOrNull<Map<OAuthProvider, NativeAuthorizer>>(NativeAuthorizers).orEmpty(),
                accountData = get(),
            )
        }
        single<StripeClient> {
            StripeClientImpl(
                httpClientFactory = get(),
                caldavUrl = { get<TasksServerEnvironment>().caldavUrl },
                json = get(),
                authorization = { tasksSessionAuthorization(get(), get()) },
                installId = { get<InstallId>().get() },
            )
        }
        single {
            StripePurchases(
                client = get(),
                entitlement = get(),
                caldavDao = get(),
                clientFactory = getOrNull(),
                accountData = get(),
                tasksPreferences = get(),
                logOnboarding = { step -> get<Reporting>().logCloudOnboarding(step) },
                analytics = get<Reporting>(),
                onPaid = { get<SyncAdapters>().sync(SyncSource.PURCHASE_COMPLETED) },
            )
        } binds arrayOf(StripeCheckouts::class, PurchaseClaim::class)
        single<PaymentRequiredClaim> {
            PaymentRequiredClaims { listOfNotNull(get<StripePurchases>(), getOrNull<AppStorePurchases>()) }
        }
        viewModel { StripeCheckoutViewModel(purchases = get(), reporting = get(), background = get()) }
        single {
            PushTokenManager(
                tokenProvider =
                    getOrNull() ?: object : FcmTokenProvider {
                        override suspend fun getToken(): String? = null
                    },
                caldavDao = get(),
                tasksClientProvider = get(),
                scope = get(),
            )
        }
        factoryOf(::TaskMigrator)
        factoryOf(::iCalendar)
        factoryOf(::CaldavSynchronizer)
        single {
            TagMetadataSync(
                caldavDao = get(),
                tagDataDao = get(),
                provider = get(),
                vtodoCache = get(),
                preferences = get(),
            )
        }
        factory<TagMetadataEditor> { get<TagMetadataSync>() }
        factory<TagMetadataActivation> { get<TagMetadataSync>() }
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
        factory<SignInHandler> {
            TasksOrgAccountSignInHandler(
                delegate = get(PlatformSignInHandler),
                caldavDao = get(),
            )
        }
        viewModel {
            DrawerViewModel(
                filterProvider = get(),
                taskDao = get(),
                caldavDao = get(),
                tasksPreferences = get(),
                purchaseState = get(),
                refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
            )
        }
        viewModel { params ->
            FilterPickerViewModel(
                filterProvider = get(),
                caldavDao = get(),
                tasksPreferences = get(),
                purchaseState = get(),
                refreshBroadcaster = get<ComposeRefreshBroadcaster>(),
                listsOnly = params.get(),
                refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
            )
        }
        single {
            FilterPreferenceCodec(
                filterDao = get(),
                tagDataDao = get(),
                caldavDao = get(),
                locationDao = get(),
            )
        }
        single<QueryPreferences> { DataStoreQueryPreferences(get()) }
        single<NewListAccounts> { TasksNewListAccounts(get(), get()) }
        viewModel { params ->
            BoardViewModel(
                filter = params.get<Filter>(),
                taskDao = get(),
                taskSaver = get(),
                taskCompleter = get(),
                caldavDao = get(),
                googleTaskDao = get(),
                queryPreferences = get(),
                refreshBroadcaster = get(),
                formatHeaders = get<HeaderFormatter>()::headerStrings,
                refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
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
                refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
            )
        }
        viewModel { params ->
            val destination = params.get<TaskEditDestination>()
            val newTaskCreator = NewTaskCreator(get(), get(), get())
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
                    newTaskCreator.create(remoteId, destination.listId, destination.tagUuid)
                },
                refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
            )
        }
        viewModel { ReminderControlSetViewModel() }
        viewModel {
            TagPickerViewModel(
                tagDataDao = get(),
                syncAdapters = get(),
            )
        }
        viewModel {
            SortSettingsViewModel(
                preferences = get(),
                reporting = get(),
                refreshBroadcaster = get(),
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
                tasksPreferences = get(),
                purchaseState = get(),
                isDark = params.get(),
                account = params.get(),
                calendar = params.get(),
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
            isDark = params.get(),
            tagData = params.get(),
        )
    }
    viewModel { params ->
        MicrosoftListSettingsViewModel(
            caldavDao = get(),
            taskDeleter = get(),
            reporting = get(),
            clientProvider = get(),
            purchaseState = get(),
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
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
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
        )
    }
    viewModel { params ->
        EtebaseCalendarSettingsViewModel(
            caldavDao = get(),
            clientProvider = get(),
            taskDeleter = get(),
            reporting = get(),
            purchaseState = get(),
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
        )
    }
    singleOf(::TasksServerEnvironment)
    single { InstallId(get()) }
    single { TasksAccountDataRepository(getOrNull(), get(), get()) }
    single<DesktopLinkClient> {
        val serverEnvironment = get<TasksServerEnvironment>()
        val purchaseEntitlement = get<PurchaseEntitlement>()
        DesktopLinkClientImpl(
            httpClientFactory = get(),
            caldavUrl = { serverEnvironment.caldavUrl },
            json = get(),
            storeEntitlement = { jwt, refreshToken, sku, formattedPrice ->
                purchaseEntitlement.storeEntitlement(
                    jwt = jwt,
                    refreshToken = refreshToken,
                    sku = sku,
                    formattedPrice = formattedPrice,
                    provider = EntitlementProvider.PLAY,
                )
            },
        )
    }
    single {
        GitHubSponsorVerifier(
            httpClientFactory = get(),
            serverEnvironment = get(),
            purchaseEntitlement = get(),
            json = get(),
            installId = { get<InstallId>().get() },
        )
    }
    single<GitHubSponsorClient> {
        GitHubSponsorOAuthClient(
            verify = get<GitHubSponsorVerifier>()::verify,
            redirect = get(),
        )
    }
    single {
        TasksOAuthSignIn(
            caldavDao = get(),
            encryption = get(),
            serverEnvironment = get(),
            clientFactory = get(),
            purchaseClaim = PurchaseClaims(
                listOfNotNull(get<PurchaseClaim>(), getOrNull<AppStorePurchases>())
            ),
            pushTokenManager = get(),
            analytics = get<Reporting>(),
            oauthClient = get(SignInOAuthClient),
            redirect = get(),
            nativeAuthorizers = getOrNull<Map<OAuthProvider, NativeAuthorizer>>(NativeAuthorizers).orEmpty(),
            accountData = get(),
        )
    }
    single<StripeClient> {
        StripeClientImpl(
            httpClientFactory = get(),
            caldavUrl = { get<TasksServerEnvironment>().caldavUrl },
            json = get(),
            authorization = { tasksSessionAuthorization(get(), get()) },
            installId = { get<InstallId>().get() },
        )
    }
    single {
        StripePurchases(
            client = get(),
            entitlement = get(),
            caldavDao = get(),
            clientFactory = getOrNull(),
            accountData = get(),
            tasksPreferences = get(),
            logOnboarding = { step -> get<Reporting>().logCloudOnboarding(step) },
            analytics = get<Reporting>(),
            onPaid = { get<SyncAdapters>().sync(SyncSource.PURCHASE_COMPLETED) },
        )
    } binds arrayOf(StripeCheckouts::class, PurchaseClaim::class)
    single<PaymentRequiredClaim> {
        PaymentRequiredClaims { listOfNotNull(get<StripePurchases>(), getOrNull<AppStorePurchases>()) }
    }
    viewModel { StripeCheckoutViewModel(purchases = get(), reporting = get(), background = get()) }
    single {
        PushTokenManager(
            tokenProvider = getOrNull() ?: object : FcmTokenProvider {
                override suspend fun getToken(): String? = null
            },
            caldavDao = get(),
            tasksClientProvider = get(),
            scope = get(),
        )
    }
    factoryOf(::TaskMigrator)
    factoryOf(::iCalendar)
    factoryOf(::CaldavSynchronizer)
    single {
        TagMetadataSync(
            caldavDao = get(),
            tagDataDao = get(),
            provider = get(),
            vtodoCache = get(),
            preferences = get(),
        )
    }
    factory<TagMetadataEditor> { get<TagMetadataSync>() }
    factory<TagMetadataActivation> { get<TagMetadataSync>() }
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
    factory<SignInHandler> {
        TasksOrgAccountSignInHandler(
            delegate = get(PlatformSignInHandler),
            caldavDao = get(),
        )
    }
    viewModel {
        DrawerViewModel(
            filterProvider = get(),
            taskDao = get(),
            caldavDao = get(),
            tasksPreferences = get(),
            purchaseState = get(),
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
        )
    }
    viewModel { params ->
        FilterPickerViewModel(
            filterProvider = get(),
            caldavDao = get(),
            tasksPreferences = get(),
            purchaseState = get(),
            refreshBroadcaster = get<ComposeRefreshBroadcaster>(),
            listsOnly = params.get(),
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
        )
    }
    single {
        FilterPreferenceCodec(
            filterDao = get(),
            tagDataDao = get(),
            caldavDao = get(),
            locationDao = get(),
        )
    }
    single<QueryPreferences> { DataStoreQueryPreferences(get()) }
    single<NewListAccounts> { TasksNewListAccounts(get(), get()) }
    viewModel { params ->
        BoardViewModel(
            filter = params.get<Filter>(),
            taskDao = get(),
            taskSaver = get(),
            taskCompleter = get(),
            caldavDao = get(),
            googleTaskDao = get(),
            queryPreferences = get(),
            refreshBroadcaster = get(),
            purchaseState = get(),
            formatHeaders = get<HeaderFormatter>()::headerStrings,
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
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
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
        )
    }
    viewModel { params ->
        val destination = params.get<TaskEditDestination>()
        val newTaskCreator = NewTaskCreator(get(), get(), get())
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
                newTaskCreator.create(remoteId, destination.listId, destination.tagUuid)
            },
            refreshFlow = get<ComposeRefreshBroadcaster>().refreshes,
        )
    }
    viewModel { ReminderControlSetViewModel() }
    viewModel {
        TagPickerViewModel(
            tagDataDao = get(),
            syncAdapters = get(),
        )
    }
    viewModel {
        SortSettingsViewModel(
            preferences = get(),
            reporting = get(),
            refreshBroadcaster = get(),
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
            tasksPreferences = get(),
            purchaseState = get(),
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
        )
    }
}

internal val notificationDefaults = NotificationSettings()

internal val drawerDefaults = DrawerSettings()

internal val lookAndFeelDefaults = LookAndFeelSettings()

internal fun PreferencesSnapshot.lookAndFeelSettings() =
    LookAndFeelSettings(
        theme = get(TasksPreferences.theme, lookAndFeelDefaults.theme),
        themeColor = get(TasksPreferences.themeColor, lookAndFeelDefaults.themeColor),
        dynamicColor = get(TasksPreferences.dynamicColor, lookAndFeelDefaults.dynamicColor),
        markdown = get(TasksPreferences.markdown, lookAndFeelDefaults.markdown),
        openLastViewedList =
            get(
                TasksPreferences.openLastViewedList,
                lookAndFeelDefaults.openLastViewedList,
            ),
        defaultOpenFilter = get(TasksPreferences.defaultOpenFilter, "").takeIf { it.isNotBlank() },
        languageTag = get(TasksPreferences.languageTag, "").takeIf { it.isNotBlank() },
    )

internal fun PreferencesSnapshot.drawerSettings() =
    DrawerSettings(
        filtersEnabled = get(TasksPreferences.filtersEnabled, drawerDefaults.filtersEnabled),
        todayFilter = get(TasksPreferences.showTodayFilter, drawerDefaults.todayFilter),
        recentlyModifiedFilter =
            get(
                TasksPreferences.showRecentlyModifiedFilter,
                drawerDefaults.recentlyModifiedFilter,
            ),
        tagsEnabled = get(TasksPreferences.tagsEnabled, drawerDefaults.tagsEnabled),
        hideUnusedTags = get(TasksPreferences.tagsHideUnused, drawerDefaults.hideUnusedTags),
        placesEnabled = get(TasksPreferences.placesEnabled, drawerDefaults.placesEnabled),
        hideUnusedPlaces = get(TasksPreferences.placesHideUnused, drawerDefaults.hideUnusedPlaces),
    )

internal val taskSettingDefaults = TaskDefaultSettings()

internal fun PreferencesSnapshot.notificationSettings() =
    NotificationSettings(
        notificationsEnabled =
            get(
                TasksPreferences.notificationsEnabled,
                notificationDefaults.notificationsEnabled,
            ),
        persistentNotifications =
            get(
                TasksPreferences.persistentNotifications,
                notificationDefaults.persistentNotifications,
            ),
        wearableNotifications =
            get(
                TasksPreferences.wearableNotifications,
                notificationDefaults.wearableNotifications,
            ),
        bundleNotifications =
            get(
                TasksPreferences.bundleNotifications,
                notificationDefaults.bundleNotifications,
            ),
        voiceReminders = get(TasksPreferences.voiceReminders, notificationDefaults.voiceReminders),
        swipeToSnoozeEnabled =
            get(
                TasksPreferences.swipeToSnoozeEnabled,
                notificationDefaults.swipeToSnoozeEnabled,
            ),
        swipeToSnoozeMinutes =
            get(
                TasksPreferences.swipeToSnoozeMinutes,
                notificationDefaults.swipeToSnoozeMinutes,
            ),
        defaultRemindersEnabled =
            get(
                TasksPreferences.defaultRemindersEnabled,
                notificationDefaults.defaultRemindersEnabled,
            ),
        defaultReminderTime =
            get(
                TasksPreferences.defaultReminderTime,
                notificationDefaults.defaultReminderTime,
            ),
        quietHoursEnabled =
            get(
                TasksPreferences.quietHoursEnabled,
                notificationDefaults.quietHoursEnabled,
            ),
        quietHoursStart = get(TasksPreferences.quietHoursStart, notificationDefaults.quietHoursStart),
        quietHoursEnd = get(TasksPreferences.quietHoursEnd, notificationDefaults.quietHoursEnd),
    )

internal fun String.orNull(): String? = takeIf { it.isNotBlank() }

internal val PlatformSignInHandler = named("platformSignInHandler")

internal val SignInOAuthClient = named("signInOAuthClient")

internal val NativeAuthorizers = named("nativeAuthorizers")

expect fun platformModule(): Module
