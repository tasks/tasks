package org.tasks.injection

import android.app.NotificationManager
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import com.todoroo.astrid.alarms.AlarmCalculator
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.gcal.GCalHelper
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.todoroo.astrid.service.AndroidCleanup
import com.todoroo.astrid.service.TaskCreator
import com.todoroo.astrid.timers.TimerPlugin
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.plugins.logging.LogLevel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.tasks.BuildConfig
import org.tasks.LocalBroadcastManager
import org.tasks.R
import org.tasks.analytics.Analytics
import org.tasks.analytics.CrashReporting
import org.tasks.analytics.Firebase
import org.tasks.analytics.Reporting
import org.tasks.audio.SoundPlayer
import org.tasks.auth.DeviceGoogleTasksSignIn
import org.tasks.auth.OAuthSignInHandler
import org.tasks.auth.PurchaseClaim
import org.tasks.auth.SchemeRedirect
import org.tasks.auth.SignInHandler
import org.tasks.auth.TasksOAuthClient
import org.tasks.auth.TasksOAuthSignIn
import org.tasks.auth.TasksServerEnvironment
import org.tasks.auth.oauthClient
import org.tasks.auth.tasksOAuthSignIn
import org.tasks.billing.Inventory
import org.tasks.billing.PaymentRequiredClaim
import org.tasks.billing.PlayPurchaseStore
import org.tasks.billing.PlayPurchaseVerifier
import org.tasks.billing.PlayPurchases
import org.tasks.billing.PurchaseState
import org.tasks.billing.StoreSubscriptionProvider
import org.tasks.billing.StripePurchases
import org.tasks.broadcast.ComposeRefreshBroadcaster
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.caldav.CaldavClientProvider
import org.tasks.caldav.FileStorage
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.caldav.TasksBasicAuth
import org.tasks.caldav.VtodoCache
import org.tasks.caldav.metadata.TagMetadataSync
import org.tasks.calendars.CalendarHelper
import org.tasks.compose.accounts.Platform
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.compose.drawer.DrawerConfiguration
import org.tasks.data.OpenTaskDao
import org.tasks.data.NewListAccounts
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.SubtaskTreeWriter
import org.tasks.data.TaskSaver
import org.tasks.data.TasksNewListAccounts
import org.tasks.data.dao.AlarmDao
import org.tasks.data.dao.Astrid2ContentProviderDao
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.CompletionDao
import org.tasks.data.dao.DeletionDao
import org.tasks.data.dao.DirtyDao
import org.tasks.data.dao.FilterDao
import org.tasks.data.dao.GoogleTaskDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.NotificationDao
import org.tasks.data.dao.TagDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.dao.TaskAttachmentDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.dao.TaskListMetadataDao
import org.tasks.data.dao.UserActivityDao
import org.tasks.data.db.Database
import org.tasks.etebase.EtebaseClientProvider
import org.tasks.etebase.EtebaseSynchronizer
import org.tasks.fcm.FcmTokenProvider
import org.tasks.fcm.PushTokenManager
import org.tasks.feed.BlogFeedChecker
import org.tasks.filters.CaldavListCache
import org.tasks.filters.FilterPreferenceCodec
import org.tasks.filters.FilterProvider
import org.tasks.filters.PreferenceDrawerConfiguration
import org.tasks.gtasks.AccountManagerCredentials
import org.tasks.gtasks.GoogleAccountManager
import org.tasks.gtasks.GoogleAccountPicker
import org.tasks.http.HttpClientFactory
import org.tasks.http.KtorClientFactory
import org.tasks.http.OkHttpKtorClientFactory
import org.tasks.jobs.BackgroundWork
import org.tasks.jobs.WorkManager
import org.tasks.location.Geocoder
import org.tasks.location.LocationService
import org.tasks.notifications.Notifier
import org.tasks.opentasks.OpenTaskContentObserver
import org.tasks.opentasks.OpenTasksSynchronizer
import org.tasks.pebble.PebbleMessageHandler
import org.tasks.pebble.PebbleRefresher
import org.tasks.pebble.PebbleService
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.DefaultFilterProvider
import org.tasks.preferences.InstallId
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.reminders.Random
import org.tasks.repeats.RepeatRuleToString
import org.tasks.security.AndroidKeyStoreEncryption
import org.tasks.security.KeyStoreEncryption
import org.tasks.service.TaskCleanup
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.sync.SyncAdapters
import org.tasks.sync.microsoft.AndroidMicrosoftClientProvider
import org.tasks.sync.microsoft.MicrosoftClientProvider
import org.tasks.sync.microsoft.MicrosoftSynchronizer
import org.tasks.sync.microsoft.MicrosoftTokenProvider
import org.tasks.tasklist.HeaderFormatter
import org.tasks.filters.FilterSearch
import org.tasks.data.dao.SearchDao
import org.tasks.themes.ColorProvider
import org.tasks.viewmodel.DrawerViewModel
import org.tasks.viewmodel.PendingTaskSaves
import org.tasks.watch.WatchServiceLogic
import java.util.Locale
import java.util.concurrent.Executors
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
class ApplicationModule {
    @Provides
    @Singleton
    fun getJson(): Json = Json { ignoreUnknownKeys = true }

    @Provides
    fun getLocale(): Locale {
        return AppCompatDelegate.getApplicationLocales()
            .toLanguageTags()
            .split(",")
            .firstOrNull { it.isNotBlank() }
            ?.let { Locale.forLanguageTag(it) }
            ?: Locale.getDefault()
    }

    @Provides
    @Singleton
    fun getReporting(firebase: Firebase): Reporting = firebase

    @Provides
    @Singleton
    fun provideGoogleAccountManager(
        @ApplicationContext context: Context,
        preferences: Preferences,
    ) = GoogleAccountManager(
        context = context,
        authErrors = object : GoogleAccountManager.AuthErrorNotifications {
            override suspend fun alreadyNotified(account: String, scope: String) =
                preferences.alreadyNotified(account, scope)

            override suspend fun setAlreadyNotified(account: String, scope: String, notified: Boolean) =
                preferences.setAlreadyNotified(account, scope, notified)
        },
    )

    @Provides
    @Singleton
    fun provideAccountManagerCredentials(googleAccountManager: GoogleAccountManager) =
        AccountManagerCredentials(googleAccountManager)

    @Provides
    @Singleton
    fun provideGoogleAccountPicker(
        @ApplicationContext context: Context,
        googleAccountManager: GoogleAccountManager,
    ) = GoogleAccountPicker(context, googleAccountManager)

    @Provides
    @Singleton
    fun getAnalytics(reporting: Reporting): Analytics = reporting

    @Provides
    @Singleton
    fun getCrashReporting(reporting: Reporting): CrashReporting = reporting

    @Provides
    fun getRepeatRuleToString(locale: Locale, crashReporting: CrashReporting) =
        RepeatRuleToString(
            crashReporting = crashReporting,
            languageTag = locale.toLanguageTag(),
        )

    @Provides
    @Singleton
    fun getNotificationDao(db: Database): NotificationDao = db.notificationDao()

    @Provides
    @Singleton
    fun getTagDataDao(db: Database): TagDataDao = db.tagDataDao()

    @Provides
    @Singleton
    fun getUserActivityDao(db: Database): UserActivityDao = db.userActivityDao()

    @Provides
    @Singleton
    fun getTaskAttachmentDao(db: Database): TaskAttachmentDao = db.taskAttachmentDao()

    @Provides
    @Singleton
    fun getTaskListMetadataDao(db: Database): TaskListMetadataDao = db.taskListMetadataDao()

    @Provides
    @Singleton
    fun getGoogleTaskDao(db: Database): GoogleTaskDao = db.googleTaskDao()

    @Provides
    @Singleton
    fun getAlarmDao(db: Database): AlarmDao = db.alarmDao()

    @Provides
    @Singleton
    fun getGeofenceDao(db: Database): LocationDao = db.locationDao()

    @Provides
    @Singleton
    fun getTagDao(db: Database): TagDao = db.tagDao()

    @Provides
    @Singleton
    fun getFilterDao(db: Database): FilterDao = db.filterDao()

    @Provides
    @Singleton
    fun getCaldavDao(db: Database): CaldavDao = db.caldavDao()

    @Provides
    @Singleton
    fun getTaskDao(db: Database): TaskDao = db.taskDao()

    @Provides
    @Singleton
    fun getDirtyDao(db: Database): DirtyDao = db.dirtyDao()

    @Provides
    @Singleton
    fun getDeletionDao(db: Database): DeletionDao = db.deletionDao()

    @Provides
    @Singleton
    fun getContentProviderDao(db: Database): Astrid2ContentProviderDao = db.contentProviderDao()

    @Provides
    @Singleton
    fun getApiDao(db: Database): org.tasks.data.dao.ApiDao = db.apiDao()

    @Provides
    @Singleton
    fun getUpgraderDao(db: Database) = db.upgraderDao()

    @Provides
    @Singleton
    fun getPrincipalDao(db: Database) = db.principalDao()

    @Provides
    @Singleton
    fun getCompletionDao(db: Database) = db.completionDao()

    @Provides
    @Singleton
    fun getSearchDao(db: Database) = db.searchDao()

    @Provides
    @Singleton
    fun providePlayPurchases(
        store: PlayPurchaseStore,
        verifier: PlayPurchaseVerifier,
    ) = PlayPurchases(store, verifier).also { runBlocking { it.load() } }

    @Provides
    fun providePlayRestore(
        billing: org.tasks.billing.PlayBilling,
        purchases: PlayPurchases,
    ): org.tasks.billing.PlayRestore = org.tasks.billing.PlayBillingRestore(billing, purchases)

    @Singleton
    @ApplicationScope
    @Provides
    fun providesCoroutineScope(
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher
    ): CoroutineScope = CoroutineScope(SupervisorJob() + defaultDispatcher)

    @Provides
    fun providesNotificationManager(@ApplicationContext context: Context) =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Provides
    fun providesDrawerConfiguration(preferences: Preferences): DrawerConfiguration =
        PreferenceDrawerConfiguration(preferences)

    @Provides
    fun providesFilterSearch(
        filterProvider: FilterProvider,
        searchDao: SearchDao,
        taskDao: TaskDao,
        purchaseState: PurchaseState,
    ) = FilterSearch(
        filterProvider = filterProvider,
        searchDao = searchDao,
        taskDao = taskDao,
        purchaseState = purchaseState,
    )

    @Provides
    fun providesFilterProvider(
        filterDao: FilterDao,
        tagDataDao: TagDataDao,
        caldavDao: CaldavDao,
        drawerConfiguration: DrawerConfiguration,
        locationDao: LocationDao,
        taskDao: TaskDao,
        tasksPreferences: TasksPreferences,
        purchaseState: PurchaseState,
    ) = FilterProvider(
        filterDao = filterDao,
        tagDataDao = tagDataDao,
        caldavDao = caldavDao,
        configuration = drawerConfiguration,
        locationDao = locationDao,
        taskDao = taskDao,
        tasksPreferences = tasksPreferences,
        purchaseState = purchaseState,
    )

    @Provides
    @Singleton
    fun providesFileStorage(@ApplicationContext context: Context) =
        FileStorage(context.filesDir.absolutePath)

    @Provides
    @Singleton
    fun providesVtodoCache(caldavDao: CaldavDao, fileStorage: FileStorage) =
        VtodoCache(caldavDao, fileStorage)

    @Provides
    @Singleton
    fun providesTagMetadataSync(
        caldavDao: CaldavDao,
        tagDataDao: org.tasks.data.dao.TagDataDao,
        provider: org.tasks.caldav.CaldavClientProvider,
        vtodoCache: VtodoCache,
        tasksPreferences: TasksPreferences,
    ) = TagMetadataSync(caldavDao, tagDataDao, provider, vtodoCache, tasksPreferences)

    @Provides
    @Singleton
    fun providesKeyStoreEncryption(): KeyStoreEncryption = AndroidKeyStoreEncryption()

    @Provides
    fun providesBroadcastRefresh(localBroadcastManager: LocalBroadcastManager): RefreshBroadcaster =
        localBroadcastManager

    @Provides
    @Singleton
    fun providesComposeRefreshBroadcaster() = ComposeRefreshBroadcaster()

    @Provides
    @Singleton
    fun providesPendingTaskSaves(@ApplicationScope scope: CoroutineScope) = PendingTaskSaves(scope)

    @Provides
    @Singleton
    fun providesSubtaskTreeRegistry() = SubtaskTreeRegistry()

    @Provides
    fun providesNewListAccounts(
        caldavDao: CaldavDao,
        accountDataRepository: TasksAccountDataRepository,
    ): NewListAccounts = TasksNewListAccounts(caldavDao, accountDataRepository)

    @Provides
    fun providesSubtaskTreeWriter(
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        googleTaskDao: GoogleTaskDao,
        tagDao: TagDao,
        dirtyDao: DirtyDao,
        alarmService: AlarmService,
        taskCompleter: TaskCompleter,
        taskDeleter: TaskDeleter,
        taskSaver: TaskSaver,
        refreshBroadcaster: RefreshBroadcaster,
    ) = SubtaskTreeWriter(
        taskDao = taskDao,
        caldavDao = caldavDao,
        googleTaskDao = googleTaskDao,
        tagDao = tagDao,
        dirtyDao = dirtyDao,
        alarmService = alarmService,
        taskCompleter = taskCompleter,
        taskDeleter = taskDeleter,
        taskSaver = taskSaver,
        refreshBroadcaster = refreshBroadcaster,
    )

    @Provides
    @Singleton
    fun providesFilterPreferenceCodec(
        filterDao: FilterDao,
        tagDataDao: TagDataDao,
        caldavDao: CaldavDao,
        locationDao: LocationDao,
    ) = FilterPreferenceCodec(
        filterDao = filterDao,
        tagDataDao = tagDataDao,
        caldavDao = caldavDao,
        locationDao = locationDao,
    )

    @Provides
    fun providesPurchaseState(inventory: Inventory): PurchaseState = inventory

    @Provides
    fun providesCalendarHelper(gcalHelper: GCalHelper): CalendarHelper = gcalHelper

    @Provides
    fun providesRepeatTaskHelper(
        calendarHelper: CalendarHelper,
        alarmService: AlarmService,
        taskSaver: TaskSaver,
    ) = RepeatTaskHelper(calendarHelper, alarmService, taskSaver)

    @Provides
    fun providesSoundPlayer(
        @ApplicationContext context: Context,
        preferences: Preferences,
        notificationManager: org.tasks.notifications.NotificationManager,
    ): SoundPlayer = org.tasks.audio.AndroidSoundPlayer(context, preferences, notificationManager)

    @Provides
    fun providesTaskCompleter(
        taskDao: TaskDao,
        taskSaver: TaskSaver,
        notifier: Notifier,
        refreshBroadcaster: RefreshBroadcaster,
        repeatTaskHelper: RepeatTaskHelper,
        caldavDao: CaldavDao,
        calendarHelper: CalendarHelper,
        completionDao: CompletionDao,
        soundPlayer: SoundPlayer,
    ) = TaskCompleter(
        taskDao, taskSaver, notifier, refreshBroadcaster, repeatTaskHelper,
        caldavDao, calendarHelper, completionDao, soundPlayer,
    )

    @Provides
    @Singleton
    fun providesDrawerViewModel(
        filterProvider: FilterProvider,
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        tasksPreferences: TasksPreferences,
        purchaseState: PurchaseState,
        composeRefreshBroadcaster: ComposeRefreshBroadcaster,
    ) = DrawerViewModel(
        filterProvider = filterProvider,
        taskDao = taskDao,
        caldavDao = caldavDao,
        tasksPreferences = tasksPreferences,
        purchaseState = purchaseState,
        refreshFlow = composeRefreshBroadcaster.refreshes,
    )

    @Provides
    fun providesEtebaseSynchronizer(
        caldavDao: CaldavDao,
        dirtyDao: DirtyDao,
        refreshBroadcaster: RefreshBroadcaster,
        taskDeleter: TaskDeleter,
        clientProvider: EtebaseClientProvider,
        iCal: org.tasks.caldav.iCalendar,
        vtodoCache: VtodoCache,
        reporting: Reporting,
    ): EtebaseSynchronizer = EtebaseSynchronizer(
        caldavDao = caldavDao,
        dirtyDao = dirtyDao,
        refreshBroadcaster = refreshBroadcaster,
        taskDeleter = taskDeleter,
        clientProvider = clientProvider,
        iCal = iCal,
        vtodoCache = vtodoCache,
        reporting = reporting,
    )

    @Provides
    fun providesEtebaseClientProvider(
        @ApplicationContext context: Context,
        encryption: KeyStoreEncryption,
        caldavDao: CaldavDao,
        httpClientFactory: HttpClientFactory,
    ): EtebaseClientProvider = EtebaseClientProvider(
        filesDir = context.filesDir.absolutePath,
        encryption = encryption,
        caldavDao = caldavDao,
        httpClientFactory = httpClientFactory,
    )

    @Provides
    fun providesOpenTaskDao(
        @ApplicationContext context: Context,
        caldavDao: CaldavDao,
    ): OpenTaskDao = OpenTaskDao(
        context = context,
        caldavDao = caldavDao,
    )

    @Provides
    fun providesOpenTasksSynchronizer(
        caldavDao: CaldavDao,
        taskDeleter: TaskDeleter,
        refreshBroadcaster: RefreshBroadcaster,
        dirtyDao: DirtyDao,
        reporting: Reporting,
        iCal: org.tasks.caldav.iCalendar,
        openTaskDao: OpenTaskDao,
    ): OpenTasksSynchronizer = OpenTasksSynchronizer(
        caldavDao = caldavDao,
        taskDeleter = taskDeleter,
        refreshBroadcaster = refreshBroadcaster,
        dirtyDao = dirtyDao,
        reporting = reporting,
        iCalendar = iCal,
        openTaskDao = openTaskDao,
    )

    @Provides
    fun providesOpenTaskContentObserver(
        @ApplicationContext context: Context,
        syncAdapters: SyncAdapters,
        tasksPreferences: TasksPreferences,
    ): OpenTaskContentObserver = OpenTaskContentObserver(
        context = context,
        syncAdapters = syncAdapters,
        tasksPreferences = tasksPreferences,
    )

    @Provides
    @Singleton
    fun providesInstallId(tasksPreferences: TasksPreferences): InstallId =
        InstallId(tasksPreferences)

    @Provides
    @Singleton
    fun providesKtorClientFactory(httpClientFactory: HttpClientFactory): KtorClientFactory =
        OkHttpKtorClientFactory(httpClientFactory)

    @Provides
    fun providesCaldavClientProvider(
        encryption: KeyStoreEncryption,
        tasksPreferences: TasksPreferences,
        environment: TasksServerEnvironment,
        httpClientFactory: KtorClientFactory,
        tokenProvider: FcmTokenProvider,
        storeSubscriptionProvider: StoreSubscriptionProvider?,
    ): CaldavClientProvider = CaldavClientProvider(
        encryption = encryption,
        tasksPreferences = tasksPreferences,
        environment = environment,
        httpClientFactory = httpClientFactory,
        tokenProvider = tokenProvider,
        subscriptionProvider = {
            storeSubscriptionProvider?.current?.let { info ->
                info.purchaseToken?.let { TasksBasicAuth.SubscriptionInfo(info.sku, it) }
            }
        },
    )

    @Provides
    @Singleton
    fun providesSchemeRedirect(@ApplicationContext context: Context): SchemeRedirect =
        SchemeRedirect(context)

    @Provides
    @Singleton
    fun providesTasksOAuthClient(httpClientFactory: HttpClientFactory): TasksOAuthClient =
        httpClientFactory.oauthClient(foreground = false)

    @Provides
    fun providesSignInHandler(
        signIn: TasksOAuthSignIn,
        googleAccountPicker: GoogleAccountPicker,
        caldavDao: CaldavDao,
        firebase: Firebase,
    ): SignInHandler = OAuthSignInHandler(
        signIn = signIn,
        oauthPlatforms = setOf(Platform.TASKS_ORG),
        platformSignIns = mapOf(
            Platform.GOOGLE_TASKS to DeviceGoogleTasksSignIn(
                googleAccountPicker = googleAccountPicker,
                caldavDao = caldavDao,
                analytics = firebase,
                authorizedOnAccountChosen = true,
            ),
        ),
    )

    @Provides
    @Singleton
    fun providesTasksOAuthSignIn(
        caldavDao: CaldavDao,
        encryption: KeyStoreEncryption,
        environment: TasksServerEnvironment,
        clientProvider: CaldavClientProvider,
        redirect: SchemeRedirect,
        httpClientFactory: HttpClientFactory,
        purchaseClaim: PurchaseClaim,
        pushTokenManager: PushTokenManager,
        firebase: Firebase,
        accountData: TasksAccountDataRepository,
    ): TasksOAuthSignIn = httpClientFactory.tasksOAuthSignIn(
        caldavDao = caldavDao,
        encryption = encryption,
        serverEnvironment = environment,
        clientFactory = clientProvider,
        purchaseClaim = purchaseClaim,
        pushTokenManager = pushTokenManager,
        analytics = firebase,
        redirect = redirect,
        accountData = accountData,
    )

    @Provides
    @Singleton
    fun providesNotifier(notificationManager: org.tasks.notifications.NotificationManager): Notifier =
        notificationManager

    @Provides
    @Singleton
    fun providesAppPreferences(preferences: Preferences): AppPreferences =
        preferences

    @Provides
    fun providesAlarmCalculator(): AlarmCalculator =
        AlarmCalculator(Random())

    @Provides
    fun providesAlarmService(
        alarmDao: AlarmDao,
        taskDao: TaskDao,
        dirtyDao: DirtyDao,
        refreshBroadcaster: RefreshBroadcaster,
        notifier: Notifier,
        alarmCalculator: AlarmCalculator,
        preferences: AppPreferences,
    ): AlarmService =
        AlarmService(alarmDao, taskDao, dirtyDao, refreshBroadcaster, notifier, alarmCalculator, preferences)

    @Provides
    @Singleton
    fun providesBackgroundWork(workManager: WorkManager): BackgroundWork = workManager

    @Provides
    @Singleton
    fun providesBlogFeedChecker(
        httpClientFactory: HttpClientFactory,
        tasksPreferences: TasksPreferences,
        appPreferences: AppPreferences,
        crashReporting: CrashReporting,
    ) = BlogFeedChecker(httpClientFactory, tasksPreferences, appPreferences, crashReporting)

    @Provides
    fun providesTaskMover(
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        googleTaskDao: GoogleTaskDao,
        dirtyDao: DirtyDao,
        preferences: Preferences,
        refreshBroadcaster: RefreshBroadcaster,
        taskDeleter: TaskDeleter,
    ) = org.tasks.data.TaskMover(
        taskDao = taskDao,
        caldavDao = caldavDao,
        googleTaskDao = googleTaskDao,
        dirtyDao = dirtyDao,
        appPreferences = preferences,
        refreshBroadcaster = refreshBroadcaster,
        taskDeleter = taskDeleter,
    )

    @Provides
    @Singleton
    fun providesTaskSaver(
        taskDao: TaskDao,
        refreshBroadcaster: RefreshBroadcaster,
        notifier: Notifier,
        locationService: LocationService,
        timerPlugin: TimerPlugin,
        backgroundWork: BackgroundWork,
        caldavDao: CaldavDao,
    ) = TaskSaver(taskDao, refreshBroadcaster, notifier, locationService, timerPlugin, backgroundWork, caldavDao)

    @Provides
    fun providesTimerPlugin(
        notifier: Notifier,
        taskDao: TaskDao,
    ) = TimerPlugin(notifier, taskDao)

    @Provides
    fun providesCaldavSynchronizer(
        caldavDao: CaldavDao,
        dirtyDao: DirtyDao,
        refreshBroadcaster: RefreshBroadcaster,
        taskDeleter: org.tasks.service.TaskDeleter,
        reporting: org.tasks.analytics.Reporting,
        provider: org.tasks.caldav.CaldavClientProvider,
        iCal: org.tasks.caldav.iCalendar,
        principalDao: org.tasks.data.dao.PrincipalDao,
        vtodoCache: VtodoCache,
        accountDataRepository: org.tasks.caldav.TasksAccountDataRepository,
        tagMetadataSync: TagMetadataSync,
        stripePurchases: dagger.Lazy<StripePurchases>,
    ) = org.tasks.caldav.CaldavSynchronizer(
        caldavDao, dirtyDao, refreshBroadcaster, taskDeleter, reporting,
        provider, iCal, principalDao, vtodoCache, accountDataRepository, tagMetadataSync,
        PaymentRequiredClaim { stripePurchases.get().claimForPaymentRequired() },
    )

    @Provides
    @Singleton
    fun providesMicrosoftClientProvider(
        @ApplicationContext context: Context,
        httpClientFactory: HttpClientFactory,
        caldavDao: CaldavDao,
        tokenProvider: MicrosoftTokenProvider,
    ): MicrosoftClientProvider = AndroidMicrosoftClientProvider(
        context = context,
        okHttpClientFactory = httpClientFactory,
        caldavDao = caldavDao,
        tokens = tokenProvider,
        logLevel = if (BuildConfig.DEBUG) LogLevel.ALL else LogLevel.HEADERS,
    )

    @Provides
    fun providesMicrosoftSynchronizer(
        caldavDao: CaldavDao,
        taskDao: TaskDao,
        dirtyDao: DirtyDao,
        taskSaver: TaskSaver,
        refreshBroadcaster: RefreshBroadcaster,
        taskDeleter: TaskDeleter,
        reporting: Reporting,
        clientProvider: MicrosoftClientProvider,
        tagDao: TagDao,
        tagDataDao: TagDataDao,
        appPreferences: AppPreferences,
        vtodoCache: VtodoCache,
        taskCreator: TaskCreator,
        defaultFilterProvider: DefaultFilterProvider,
    ): MicrosoftSynchronizer = MicrosoftSynchronizer(
        caldavDao = caldavDao,
        taskDao = taskDao,
        dirtyDao = dirtyDao,
        taskSaver = taskSaver,
        refreshBroadcaster = refreshBroadcaster,
        taskDeleter = taskDeleter,
        reporting = reporting,
        clientProvider = clientProvider,
        tagDao = tagDao,
        tagDataDao = tagDataDao,
        appPreferences = appPreferences,
        vtodoCache = vtodoCache,
        createTask = { taskCreator.createWithValues("") },
        setDefaultList = { defaultFilterProvider.defaultList = it },
    )

    @Provides
    fun providesICalendar(
        tagDataDao: TagDataDao,
        preferences: AppPreferences,
        locationDao: LocationDao,
        geocoder: Geocoder,
        locationService: LocationService,
        tagDao: TagDao,
        taskDao: TaskDao,
        dirtyDao: DirtyDao,
        taskSaver: TaskSaver,
        caldavDao: CaldavDao,
        alarmDao: AlarmDao,
        alarmService: AlarmService,
        vtodoCache: VtodoCache,
        notifier: Notifier,
    ) = org.tasks.caldav.iCalendar(
        tagDataDao, preferences, locationDao, geocoder, locationService,
        tagDao, taskDao, dirtyDao, taskSaver, caldavDao, alarmDao, alarmService, vtodoCache, notifier,
    )

    @Provides
    @Singleton
    fun providesSyncAdapters(
        backgroundWork: BackgroundWork,
        caldavDao: CaldavDao,
        dirtyDao: DirtyDao,
        openTaskDao: OpenTaskDao,
        tasksPreferences: TasksPreferences,
        refreshBroadcaster: RefreshBroadcaster,
    ) = SyncAdapters(
        backgroundWork = backgroundWork,
        caldavDao = caldavDao,
        dirtyDao = dirtyDao,
        openTaskListsActive = { openTaskDao.hasActiveLists() },
        tasksPreferences = tasksPreferences,
        refreshBroadcaster = refreshBroadcaster,
        coroutineContext = Executors.newSingleThreadExecutor().asCoroutineDispatcher(),
    )

    @Provides
    fun providesFcmTokenProvider(firebase: Firebase): FcmTokenProvider = firebase

    @Provides
    @Singleton
    fun providesPushTokenManager(
        tokenProvider: FcmTokenProvider,
        caldavDao: CaldavDao,
        caldavClientProvider: CaldavClientProvider,
        @ApplicationScope scope: CoroutineScope,
    ) = PushTokenManager(tokenProvider, caldavDao, caldavClientProvider, scope)

    @Provides
    fun providesApiTaskFactory(impl: org.tasks.api.AppApiTaskFactory): org.tasks.api.ApiTaskFactory = impl

    @Provides
    @Singleton
    fun providesApiQueryEngine(database: Database) = org.tasks.api.ApiQueryEngine(database)

    @Provides
    @Singleton
    fun providesApiListManager(
        caldavDao: CaldavDao,
        taskDeleter: TaskDeleter,
        caldavClientProvider: CaldavClientProvider,
        etebaseClientProvider: EtebaseClientProvider,
        microsoftClientProvider: MicrosoftClientProvider,
        invokerFactory: org.tasks.googleapis.InvokerFactory,
    ) = org.tasks.api.ApiListManager(
        caldavDao = caldavDao,
        taskDeleter = taskDeleter,
        caldavClientProvider = caldavClientProvider,
        etebaseClientProvider = etebaseClientProvider,
        microsoftClientProvider = microsoftClientProvider,
        gtasksInvoker = { invokerFactory.getGtasksInvoker(it.username!!) },
    )

    @Provides
    @Singleton
    fun providesApiWriter(
        apiDao: org.tasks.data.dao.ApiDao,
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        tagDao: TagDao,
        tagDataDao: TagDataDao,
        alarmDao: AlarmDao,
        locationDao: LocationDao,
        taskFactory: org.tasks.api.ApiTaskFactory,
        taskSaver: TaskSaver,
        taskCompleter: TaskCompleter,
        taskMover: org.tasks.data.TaskMover,
        taskDeleter: TaskDeleter,
        alarmService: AlarmService,
        locationService: LocationService,
        listManager: org.tasks.api.ApiListManager,
        tagMetadataSync: TagMetadataSync,
    ) = org.tasks.api.ApiWriter(
        apiDao = apiDao,
        taskDao = taskDao,
        caldavDao = caldavDao,
        tagDao = tagDao,
        tagDataDao = tagDataDao,
        alarmDao = alarmDao,
        locationDao = locationDao,
        taskFactory = taskFactory,
        taskSaver = taskSaver,
        taskCompleter = taskCompleter,
        taskMover = taskMover,
        taskDeleter = taskDeleter,
        alarmService = alarmService,
        locationService = locationService,
        listManager = listManager,
        tagMetadataEditor = tagMetadataSync,
    )

    @Provides
    fun providesTaskCleanup(impl: AndroidCleanup): TaskCleanup = impl

    @Provides
    fun providesTaskDeleter(
        deletionDao: DeletionDao,
        taskDao: TaskDao,
        caldavDao: CaldavDao,
        refreshBroadcaster: RefreshBroadcaster,
        vtodoCache: VtodoCache,
        tasksPreferences: TasksPreferences,
        taskCleanup: TaskCleanup,
    ) = TaskDeleter(deletionDao, taskDao, caldavDao, refreshBroadcaster, vtodoCache, tasksPreferences, taskCleanup)

    @Provides
    fun providesTaskMigrator(
        clientProvider: org.tasks.caldav.CaldavClientProvider,
        caldavDao: CaldavDao,
        syncAdapters: org.tasks.sync.SyncAdapters,
        taskDeleter: TaskDeleter,
    ) = org.tasks.service.TaskMigrator(clientProvider, caldavDao, syncAdapters, taskDeleter)

    @Provides
    @Singleton
    fun providesTasksServerEnvironment(
        tasksPreferences: TasksPreferences,
    ) = TasksServerEnvironment(
        tasksPreferences = tasksPreferences,
    )

    @Provides
    @Singleton
    fun providesTasksAccountDataRepository(
        provider: CaldavClientProvider,
        caldavDao: CaldavDao,
        tasksPreferences: TasksPreferences,
    ) = TasksAccountDataRepository(provider, caldavDao, tasksPreferences)

    @Provides
    fun providesPebbleRefresher(
        @ApplicationContext context: Context,
    ) = PebbleRefresher(context)

    @Provides
    @Singleton
    fun providesCaldavListCache(caldavDao: CaldavDao) = CaldavListCache(caldavDao)

    @Provides
    @Singleton
    fun providesHeaderFormatter(caldavLists: CaldavListCache) = HeaderFormatter(caldavLists)

    @Provides
    @Singleton
    fun providesChipDataProvider(
        caldavLists: CaldavListCache,
        tagDataDao: TagDataDao,
        refreshBroadcaster: RefreshBroadcaster,
    ) = ChipDataProvider(caldavLists, tagDataDao, refreshBroadcaster)

    @Provides
    fun providesWatchServiceLogic(
        taskDao: TaskDao,
        taskSaver: TaskSaver,
        preferences: Preferences,
        taskCompleter: TaskCompleter,
        headerFormatter: HeaderFormatter,
        analytics: Analytics,
        filterProvider: FilterProvider,
        purchaseState: PurchaseState,
        colorProvider: ColorProvider,
        defaultFilterProvider: DefaultFilterProvider,
        taskCreator: TaskCreator,
        @ApplicationContext context: Context,
    ) = WatchServiceLogic(
        taskDao = taskDao,
        taskSaver = taskSaver,
        appPreferences = preferences,
        taskCompleter = taskCompleter,
        headerFormatter = headerFormatter,
        analytics = analytics,
        filterProvider = filterProvider,
        purchaseState = purchaseState,
        colorProvider = colorProvider,
        defaultFilterProvider = defaultFilterProvider,
        taskCreator = taskCreator,
        context = context,
    )

    @Provides
    fun providesPebbleMessageHandler(
        watchServiceLogic: WatchServiceLogic,
        firebase: Firebase,
    ) = PebbleMessageHandler(
        watchService = watchServiceLogic,
        analytics = firebase,
    )

    @Provides
    @Singleton
    fun providesPebbleService(
        @ApplicationContext context: Context,
        messageHandler: PebbleMessageHandler,
        @ApplicationScope scope: CoroutineScope,
    ) = PebbleService(context, messageHandler, scope)
}
