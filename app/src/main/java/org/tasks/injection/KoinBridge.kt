package org.tasks.injection

import android.app.Application
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.todoroo.astrid.timers.TimerPlugin
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import org.tasks.PlatformConfiguration
import org.tasks.analytics.Reporting
import org.tasks.api.ApiQueryEngine
import org.tasks.api.ApiWriter
import org.tasks.auth.SignInHandler
import org.tasks.auth.TasksOrgAccountSignInHandler
import org.tasks.auth.TasksServerEnvironment
import org.tasks.billing.DesktopLinkService
import org.tasks.billing.GitHubSponsorClient
import org.tasks.billing.PurchaseState
import org.tasks.billing.QrScanner
import org.tasks.billing.StripeCheckouts
import org.tasks.billing.StripePurchases
import org.tasks.billing.SubscriptionProvider
import org.tasks.broadcast.ComposeRefreshBroadcaster
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.broadcast.RefreshEvents
import org.tasks.caldav.CaldavClientFactory
import org.tasks.caldav.CaldavSynchronizer
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.caldav.VtodoCache
import org.tasks.caldav.iCalendar
import org.tasks.caldav.metadata.TagMetadataActivation
import org.tasks.caldav.metadata.TagMetadataEditor
import org.tasks.caldav.metadata.TagMetadataSync
import org.tasks.compose.AndroidAppPlatform
import org.tasks.compose.AppPlatform
import org.tasks.logging.AndroidLogExporter
import org.tasks.logging.LogExporter
import org.tasks.billing.StoreBillingProvider
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.data.NewListAccounts
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.SubtaskTreeWriter
import org.tasks.data.TaskMover
import org.tasks.data.TaskSaver
import org.tasks.data.dao.AlarmDao
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.DeletionDao
import org.tasks.data.dao.GoogleTaskDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.PrincipalDao
import org.tasks.data.dao.SearchDao
import org.tasks.data.dao.TagDao
import org.tasks.data.dao.TagDataDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.db.Database
import org.tasks.di.appModule
import org.tasks.etebase.EtebaseClientFactory
import org.tasks.etebase.EtebaseClientProvider
import org.tasks.etebase.EtebaseSynchronizer
import org.tasks.fcm.PushTokenManager
import org.tasks.filters.CaldavListCache
import org.tasks.filters.FilterPreferenceCodec
import org.tasks.filters.FilterProvider
import org.tasks.filters.FilterSearch
import org.tasks.jobs.BackgroundWork
import org.tasks.notifications.Notifier
import org.tasks.preferences.AppPreferences
import org.tasks.preferences.InstallId
import org.tasks.preferences.Preferences
import org.tasks.preferences.QueryPreferences
import org.tasks.preferences.TasksPreferences
import org.tasks.repeats.RepeatRuleToString
import org.tasks.security.Encryption
import org.tasks.security.KeyStoreEncryption
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.service.TaskMigrator
import org.tasks.service.UpgradeState
import org.tasks.sync.SyncAdapters
import org.tasks.sync.microsoft.MicrosoftClientProvider
import org.tasks.tasklist.HeaderFormatter
import org.tasks.googleapis.InvokerFactory
import org.tasks.viewmodel.GoogleTaskListSettingsViewModel
import org.tasks.di.savedStateHandleOrNull
import org.tasks.viewmodel.PendingTaskSaves

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HiltBridge {
    fun database(): Database
    fun caldavDao(): CaldavDao
    fun tagDataDao(): TagDataDao
    fun tasksPreferences(): TasksPreferences
    fun preferences(): Preferences
    fun appPreferences(): AppPreferences
    fun reporting(): Reporting
    fun purchaseState(): PurchaseState
    fun syncAdapters(): SyncAdapters
    fun stripePurchases(): StripePurchases
    fun subscriptionProvider(): SubscriptionProvider
    fun pendingTaskSaves(): PendingTaskSaves
    fun repeatRuleToString(): RepeatRuleToString
    fun qrScanner(): QrScanner
    fun desktopLinkService(): DesktopLinkService
    fun newListAccounts(): NewListAccounts
    fun gitHubSponsorClient(): GitHubSponsorClient
    fun refreshBroadcaster(): RefreshBroadcaster
    @ApplicationScope fun applicationScope(): CoroutineScope
    fun vtodoCache(): VtodoCache
    fun tasksServerEnvironment(): TasksServerEnvironment
    fun headerFormatter(): HeaderFormatter
    fun chipDataProvider(): ChipDataProvider
    fun caldavListCache(): CaldavListCache
    fun taskSaver(): TaskSaver
    fun filterPreferenceCodec(): FilterPreferenceCodec
    fun installId(): InstallId
    fun subtaskTreeRegistry(): SubtaskTreeRegistry
    fun upgradeState(): UpgradeState
    fun apiQueryEngine(): ApiQueryEngine
    fun tagMetadataSync(): TagMetadataSync
    fun tagMetadataEditor(): TagMetadataEditor
    fun tasksAccountDataRepository(): TasksAccountDataRepository
    fun apiWriter(): ApiWriter
    fun alarmService(): AlarmService
    fun timerPlugin(): TimerPlugin
    fun taskMover(): TaskMover
    fun taskMigrator(): TaskMigrator
    fun taskDeleter(): TaskDeleter
    fun subtaskTreeWriter(): SubtaskTreeWriter
    fun iCalendar(): iCalendar
    fun etebaseSynchronizer(): EtebaseSynchronizer
    fun caldavSynchronizer(): CaldavSynchronizer
    fun taskCompleter(): TaskCompleter
    fun repeatTaskHelper(): RepeatTaskHelper
    fun filterProvider(): FilterProvider
    fun filterSearch(): FilterSearch
    fun platformConfiguration(): PlatformConfiguration
    fun notifier(): Notifier
    fun backgroundWork(): BackgroundWork
    fun signInHandler(): SignInHandler
    fun pushTokenManager(): PushTokenManager
    fun taskDao(): TaskDao
    fun locationDao(): LocationDao
    fun principalDao(): PrincipalDao
    fun googleTaskDao(): GoogleTaskDao
    fun deletionDao(): DeletionDao
    fun searchDao(): SearchDao
    fun tagDao(): TagDao
    fun alarmDao(): AlarmDao
    fun caldavClientFactory(): CaldavClientFactory
    fun keyStoreEncryption(): KeyStoreEncryption
    fun etebaseClientProvider(): EtebaseClientProvider
    fun microsoftClientProvider(): MicrosoftClientProvider
    fun stripeCheckouts(): StripeCheckouts
    fun composeRefreshBroadcaster(): ComposeRefreshBroadcaster
    fun appPlatform(): AndroidAppPlatform
    fun invokerFactory(): InvokerFactory
    fun logExporter(): AndroidLogExporter
    fun storeBillingProvider(): StoreBillingProvider?
}

fun hiltForwardsModule(bridge: HiltBridge): Module = module {
    factory { bridge.database() }
    factory { bridge.caldavDao() }
    factory { bridge.tagDataDao() }
    factory { bridge.tasksPreferences() }
    factory { bridge.preferences() }
    factory { bridge.appPreferences() }
    factory<QueryPreferences> { bridge.preferences() }
    factory { bridge.reporting() }
    factory { bridge.purchaseState() }
    factory { bridge.syncAdapters() }
    factory { bridge.stripePurchases() }
    factory { bridge.subscriptionProvider() }
    factory { bridge.pendingTaskSaves() }
    factory { bridge.repeatRuleToString() }
    factory { bridge.qrScanner() }
    factory { bridge.desktopLinkService() }
    factory { bridge.newListAccounts() }
    factory { bridge.gitHubSponsorClient() }
    factory { bridge.refreshBroadcaster() }
    factory { bridge.applicationScope() }
    factory { bridge.vtodoCache() }
    factory { bridge.tasksServerEnvironment() }
    factory { bridge.headerFormatter() }
    factory { bridge.chipDataProvider() }
    factory { bridge.caldavListCache() }
    factory { bridge.taskSaver() }
    factory { bridge.filterPreferenceCodec() }
    factory { bridge.installId() }
    factory { bridge.subtaskTreeRegistry() }
    factory { bridge.upgradeState() }
    factory { bridge.apiQueryEngine() }
    factory { bridge.tagMetadataSync() }
    factory<TagMetadataActivation> { bridge.tagMetadataSync() }
    factory { bridge.tagMetadataEditor() }
    factory { bridge.tasksAccountDataRepository() }
    factory { bridge.apiWriter() }
    factory { bridge.alarmService() }
    factory { bridge.timerPlugin() }
    factory { bridge.taskMover() }
    factory { bridge.taskMigrator() }
    factory { bridge.taskDeleter() }
    factory { bridge.subtaskTreeWriter() }
    factory { bridge.iCalendar() }
    factory { bridge.etebaseSynchronizer() }
    factory { bridge.caldavSynchronizer() }
    factory { bridge.taskCompleter() }
    factory { bridge.repeatTaskHelper() }
    factory { bridge.filterProvider() }
    factory { bridge.filterSearch() }
    factory { bridge.platformConfiguration() }
    factory { bridge.notifier() }
    factory { bridge.backgroundWork() }
    factory(HiltSignInHandler) { bridge.signInHandler() }
    factory { bridge.pushTokenManager() }
    factory { bridge.taskDao() }
    factory { bridge.locationDao() }
    factory { bridge.principalDao() }
    factory { bridge.googleTaskDao() }
    factory { bridge.deletionDao() }
    factory { bridge.searchDao() }
    factory { bridge.tagDao() }
    factory { bridge.alarmDao() }
    factory { bridge.caldavClientFactory() }
    factory { bridge.keyStoreEncryption() }
    factory { bridge.etebaseClientProvider() }
    factory { bridge.microsoftClientProvider() }
    factory { bridge.stripeCheckouts() }
    factory { bridge.composeRefreshBroadcaster() }
    factory { bridge.appPlatform() }
    factory { bridge.invokerFactory() }
    factory { bridge.logExporter() }
    factory<Encryption> { bridge.keyStoreEncryption() }
    factory<EtebaseClientFactory> { bridge.etebaseClientProvider() }
    factory<RefreshEvents> { bridge.composeRefreshBroadcaster() }
    factory<AppPlatform> { bridge.appPlatform() }
    factory<LogExporter> { bridge.logExporter() }
}

fun storeBillingModule(provider: StoreBillingProvider?) = module {
    if (provider != null) {
        single<StoreBillingProvider> { provider }
    }
}

fun Application.startKoinOverHilt() {
    val bridge = EntryPointAccessors.fromApplication(this, HiltBridge::class.java)
    startKoin {
        androidContext(this@startKoinOverHilt)
        modules(
            hiltForwardsModule(bridge),
            storeBillingModule(bridge.storeBillingProvider()),
            appModule,
            androidAppModule,
        )
    }
}

internal val HiltSignInHandler = named("hiltSignInHandler")

val androidAppModule: Module = module {
    factory {
        TasksOrgAccountSignInHandler(delegate = get(HiltSignInHandler), caldavDao = get())
    } bind SignInHandler::class
    viewModel { params ->
        val invokers = get<InvokerFactory>()
        GoogleTaskListSettingsViewModel(
            caldavDao = get(),
            taskDeleter = get(),
            reporting = get(),
            purchaseState = get(),
            invokerFactory = { account -> invokers.getGtasksInvoker(account.username!!) },
            hasColorWheel = get<PlatformConfiguration>().supportsColorWheel,
            isDark = params.get(),
            account = params.get(),
            calendar = params.get(),
            savedStateHandle = params.savedStateHandleOrNull(),
        )
    }
}
