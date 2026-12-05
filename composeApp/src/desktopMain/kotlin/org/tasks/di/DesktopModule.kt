package org.tasks.di

import androidx.room3.Room
import at.bitfire.cert4android.CertStore
import at.bitfire.cert4android.DesktopCertStore
import at.bitfire.cert4android.DesktopUserDecisionRegistry
import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.service.CommonUpgrades
import kotlinx.coroutines.flow.Flow
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module
import org.tasks.PlatformConfiguration
import org.tasks.analytics.PostHogReporting
import org.tasks.analytics.Reporting
import org.tasks.api.ApiListManager
import org.tasks.api.ApiQueryEngine
import org.tasks.api.ApiTaskFactory
import org.tasks.api.ApiWriter
import org.tasks.api.DatabaseApiTaskFactory
import org.tasks.api.ListManager
import org.tasks.auth.LoopbackRedirect
import org.tasks.auth.OAuthProvider
import org.tasks.auth.OAuthRedirect
import org.tasks.auth.OAuthSignInHandler
import org.tasks.auth.OAuthTokenStore
import org.tasks.auth.SignInHandler
import org.tasks.auth.TasksOAuthSignIn
import org.tasks.auth.bringAppToForeground
import org.tasks.backup.shared.TasksJsonExporter
import org.tasks.billing.BillingProvider
import org.tasks.billing.EntitlementSubscriptionProvider
import org.tasks.billing.GitHubSponsorClient
import org.tasks.billing.GitHubSponsorVerifier
import org.tasks.billing.PurchaseEntitlement
import org.tasks.billing.SubscriptionProvider
import org.tasks.billing.debugProFlow
import org.tasks.caldav.FileStorage
import org.tasks.caldav.VtodoCache
import org.tasks.data.TaskCreator
import org.tasks.data.dao.CaldavDao
import org.tasks.data.db.CommonMigrations
import org.tasks.data.db.Database
import org.tasks.data.db.setBundledDriver
import org.tasks.etebase.EtebaseClientProvider
import org.tasks.extensions.desktopOpenUrl
import org.tasks.extensions.supportsSystemNotificationSettings
import org.tasks.fcm.FcmTokenProvider
import org.tasks.googleapis.GoogleTasksCredentials
import org.tasks.googleapis.GoogleTasksCredentialsProvider
import org.tasks.googleapis.ProxyAuthProvider
import org.tasks.http.DesktopCookieStorage
import org.tasks.http.DesktopOkHttpClientFactory
import org.tasks.http.KtorClientFactory
import org.tasks.http.OkHttpClientFactory
import org.tasks.kmp.JvmBuildConfig
import org.tasks.kmp.createDataStore
import org.tasks.kmp.dataStoreFileName
import org.tasks.mcp.DatabaseTasksApi
import org.tasks.mcp.DesktopMcpServerController
import org.tasks.mcp.McpServerController
import org.tasks.notifications.DesktopNotifier
import org.tasks.notifications.NotificationActionHandler
import org.tasks.notifications.NotificationScheduler
import org.tasks.notifications.Notifier
import org.tasks.notifications.NucleusLinuxNotifications
import org.tasks.notifications.NucleusMacNotifications
import org.tasks.notifications.NucleusWindowsNotifications
import org.tasks.notifications.notificationSessionToken
import org.tasks.opentasks.OpenTasksSyncer
import org.tasks.preferences.TasksPreferences
import org.tasks.security.DesktopKeyProvider
import org.tasks.security.KeyStoreEncryption
import org.tasks.service.DesktopCleanup
import org.tasks.service.TaskCleanup
import org.tasks.service.Upgrader
import org.tasks.sse.SseClient
import org.tasks.sse.SseTokenProvider
import org.tasks.sync.microsoft.MicrosoftClientProvider
import org.tasks.sync.microsoft.OkHttpMicrosoftClientProvider
import org.tasks.sync.microsoft.asMicrosoftTokenSource
import org.tasks.viewmodel.BackupsViewModel
import java.io.File
import org.tasks.compose.accounts.Platform as AccountPlatform

internal val appName: String =
    if (JvmBuildConfig.DEBUG) "Tasks.org.debug" else "Tasks.org"

internal enum class Platform { MAC, WINDOWS, LINUX }

internal fun platform(): Platform {
    val os = System.getProperty("os.name").lowercase()
    return when {
        "mac" in os || "darwin" in os -> Platform.MAC
        "win" in os -> Platform.WINDOWS
        else -> Platform.LINUX
    }
}

private val directoryLock = Any()

private var overrideResolved = false
private var cachedOverrideDir: File? = null
private var cachedDataDir: File? = null
private var cachedCookieDir: File? = null
private var cachedLogDir: File? = null

internal fun resetDirectories() =
    synchronized(directoryLock) {
        overrideResolved = false
        cachedOverrideDir = null
        cachedDataDir = null
        cachedCookieDir = null
        cachedLogDir = null
    }

private val overrideDir: File?
    get() =
        synchronized(directoryLock) {
            if (!overrideResolved) {
                cachedOverrideDir = resolveOverrideDir()
                overrideResolved = true
            }
            cachedOverrideDir
        }

private fun resolveOverrideDir(): File? {
    val path =
        System.getProperty("tasks.dataDir")?.takeIf { it.isNotBlank() }
            ?: System.getenv("TASKS_DATA_DIR")?.takeIf { it.isNotBlank() }
    return path?.let { File(it) }?.also {
        require(it.exists() || it.mkdirs()) { "Failed to create data directory: $it" }
        require(it.isDirectory) { "Data directory path is not a directory: $it" }
    }
}

val dataDir: File
    get() =
        synchronized(directoryLock) {
            cachedDataDir ?: resolveDataDir().also { cachedDataDir = it }
        }

private fun resolveDataDir(): File {
    overrideDir?.let { return it }
    val home = System.getProperty("user.home")
    val legacyDir = File(home, ".tasks.org")
    if (legacyDir.exists()) return legacyDir
    val dir =
        when (platform()) {
            Platform.MAC -> {
                File(home, "Library/Application Support/$appName")
            }

            Platform.WINDOWS -> {
                File(System.getenv("LOCALAPPDATA") ?: "$home/AppData/Local", appName)
            }

            Platform.LINUX -> {
                val xdgData = System.getenv("XDG_DATA_HOME") ?: "$home/.local/share"
                File(xdgData, appName.lowercase())
            }
        }
    return dir.also { it.mkdirs() }
}

val cookieDir: File
    get() =
        synchronized(directoryLock) {
            cachedCookieDir ?: File(dataDir, "cookies").also { cachedCookieDir = it }
        }

val logDir: File
    get() =
        synchronized(directoryLock) {
            cachedLogDir ?: resolveLogDir().also { cachedLogDir = it }
        }

private fun resolveLogDir(): File {
    overrideDir?.let { return File(it, "logs").also { d -> d.mkdirs() } }
    val home = System.getProperty("user.home")
    val dir =
        when (platform()) {
            Platform.MAC -> {
                File(home, "Library/Logs/$appName")
            }

            Platform.WINDOWS -> {
                File(dataDir, "logs")
            }

            Platform.LINUX -> {
                val xdgState = System.getenv("XDG_STATE_HOME") ?: "$home/.local/state"
                File(xdgState, "${appName.lowercase()}/logs")
            }
        }
    return dir.also { it.mkdirs() }
}

actual fun platformModule(): Module =
    module {
        includes(
            coreModule(),
            authModule(),
            dataModule(),
            mcpModule(),
            databaseModule(),
            opentasksModule(),
            exportModule(),
            purchaseModule(),
            sseModule(),
            notificationsModule(),
            viewModelModule(),
        )
    }

private fun coreModule(): Module =
    module {
        single {
            PlatformConfiguration(
                versionCode = JvmBuildConfig.VERSION_CODE,
                billingProvider = BillingProvider.STRIPE,
                supportsPlayLinkRestore = true,
                googleTasksRequiresPro = true,
                supportsCaldav = true,
                supportsEteSync = true,
                supportsGoogleTasks = true,
                supportsMicrosoft = true,
                supportsSwipeToSnooze = false,
                supportsSystemNotificationSettings = supportsSystemNotificationSettings(),
                showNotificationsEnabledSwitch = true,
                supportsLanguageSelection = true,
                localeChangeRequiresRestart = true,
                supportsMcpServer = true,
            )
        }
        single<org.tasks.analytics.Analytics> { get<Reporting>() }
        single<Reporting> {
            PostHogReporting(
                apiKey = JvmBuildConfig.POSTHOG_KEY,
                dataDir = dataDir,
                tasksPreferences = get(),
            )
        }
        single { DesktopUserDecisionRegistry() }
        single<CertStore> { DesktopCertStore(dataDir = dataDir, userDecisionRegistry = get()) }
        factory<OkHttpClientFactory> {
            DesktopOkHttpClientFactory(
                certStore = get(),
                encryption = get(),
                cookieDir = cookieDir,
            )
        }
    }

private fun authModule(): Module =
    module {
        single<GitHubSponsorClient> {
            object : GitHubSponsorClient {
                override suspend fun signIn(openUrl: (String) -> Unit): GitHubSponsorClient.VerifyResult =
                    GitHubSponsorClient.VerifyResult.Failed

                override fun toString(): String = "GitHubSponsorClient(stub)"
            }
        }
        single<OAuthRedirect> { LoopbackRedirect() }
        single<SignInHandler> {
            object : SignInHandler {
                override suspend fun signIn(
                    platform: org.tasks.compose.accounts.Platform,
                    provider: org.tasks.auth.OAuthProvider?,
                    loginHint: String?,
                    onAuthorized: () -> Unit,
                ) {
                    // Desktop sign-in handling - stub implementation
                }
            }
        }
        factory<SignInHandler>(PlatformSignInHandler) {
            val proxyAuthProvider = get<ProxyAuthProvider>()
            OAuthSignInHandler(
                signIn = get<TasksOAuthSignIn>(),
                oauthPlatforms = setOf(AccountPlatform.TASKS_ORG, AccountPlatform.GOOGLE_TASKS, AccountPlatform.MICROSOFT),
                openUrl = ::desktopOpenUrl,
                authHeader = { platform ->
                    if (platform == AccountPlatform.GOOGLE_TASKS) {
                        proxyAuthProvider.getAuthHeader()
                            ?: throw IllegalStateException("Sign in to tasks.org or link your desktop to use Google Tasks")
                    } else {
                        null
                    }
                },
                afterAuthorized = ::bringAppToForeground,
            )
        }
        single<MicrosoftClientProvider> {
            val encryption = get<KeyStoreEncryption>()
            val caldavDao = get<CaldavDao>()
            OkHttpMicrosoftClientProvider(
                okHttpClientFactory = get(),
                caldavDao = caldavDao,
                tokens = OAuthTokenStore(encryption, caldavDao, get()).asMicrosoftTokenSource(),
                cookiesStorage = { DesktopCookieStorage.forKey(cookieDir, it, encryption) },
            )
        }
        factory {
            org.tasks.googleapis.ProxyAuthProvider(
                caldavDao = get(),
                encryption = get(),
                jwtProvider = { get<PurchaseEntitlement>().getJwt() },
            )
        }
    }

private fun dataModule(): Module =
    module {
        single { get<Database>().apiDao() }
        single { ApiQueryEngine(get()) }
        single<ApiTaskFactory> {
            DatabaseApiTaskFactory(
                taskDao = get(),
                caldavDao = get(),
                googleTaskDao = get(),
                taskCreator = TaskCreator(),
                taskSaver = get(),
                defaultListProvider = get(),
                appPreferences = get(),
            )
        }
        single<GoogleTasksCredentialsProvider> {
            GoogleTasksCredentials(
                encryption = get<KeyStoreEncryption>(),
                proxyAuthProvider = get(),
                caldavDao = get(),
                oauthClient = get(),
            )
        }
        single<ListManager> {
            ApiListManager(
                caldavDao = get(),
                taskDeleter = get(),
                caldavClientProvider = get(),
                etebaseClientProvider = get(),
                microsoftClientProvider = get(),
                gtasksInvoker = { account ->
                    org.tasks.googleapis.GtasksInvoker(
                        get<GoogleTasksCredentialsProvider>().adapter(account),
                    )
                },
            )
        }
        single {
            ApiWriter(
                apiDao = get(),
                taskDao = get(),
                caldavDao = get(),
                tagDao = get(),
                tagDataDao = get(),
                alarmDao = get(),
                locationDao = get(),
                taskFactory = get(),
                taskSaver = get(),
                taskCompleter = get(),
                taskMover = get(),
                taskDeleter = get(),
                alarmService = get(),
                locationService = get(),
                listManager = get(),
                tagMetadataEditor = get(),
            )
        }
        single { DatabaseTasksApi(engine = get(), writer = get()) }
    }

private fun mcpModule(): Module =
    module {
        single {
            DesktopMcpServerController(
                preferences = get(),
                encryption = get(),
                api = get(),
                analytics = get(),
                scope = get(),
            )
        }
        single<McpServerController> { get<DesktopMcpServerController>() }
        single {
            KeyStoreEncryption(
                DesktopKeyProvider(
                    serviceName = "Tasks.org",
                    accountName = "encryption-key",
                    fallbackKeyFile = File(dataDir, ".key"),
                    hasEncryptedData = { File(dataDir, PurchaseEntitlement.FILE_NAME).exists() },
                ),
            )
        }
    }

private fun databaseModule(): Module =
    module {
        single<Database> {
            val dbFile = File(dataDir, Database.NAME)
            Room
                .databaseBuilder<Database>(name = dbFile.absolutePath)
                .setBundledDriver()
                .addMigrations(*CommonMigrations.all)
                .addCallback(Database.CALLBACK)
                .build()
        }
        single {
            val dataStoreFile = File(dataDir, dataStoreFileName)
            TasksPreferences(createDataStore { dataStoreFile.absolutePath })
        }
        factory { Upgrader(get(), get(), CommonUpgrades.all(get(), get<KeyStoreEncryption>(), get())) }
        factory {
            FileStorage(dataDir.absolutePath)
        }
        factory {
            EtebaseClientProvider(
                filesDir = dataDir.absolutePath,
                encryption = get(),
                caldavDao = get(),
                httpClientFactory = get(),
            )
        }
    }

private fun opentasksModule(): Module =
    module {
        factory<OpenTasksSyncer> {
            val caldavDao = get<org.tasks.data.dao.CaldavDao>()
            val refreshBroadcaster = get<org.tasks.broadcast.RefreshBroadcaster>()
            object : OpenTasksSyncer {
                override suspend fun sync(hasPro: Boolean) {
                    caldavDao.getAccounts(org.tasks.data.entity.CaldavAccount.TYPE_OPENTASKS).forEach { account ->
                        account.error = "OpenTasks sync is not supported on desktop"
                        caldavDao.update(account)
                        refreshBroadcaster.broadcastRefresh()
                    }
                }
            }
        }
    }

private fun exportModule(): Module =
    module {
        factoryOf(::VtodoCache)
        single {
            TasksJsonExporter(
                taskDao = get(),
                alarmDao = get(),
                locationDao = get(),
                tagDao = get(),
                userActivityDao = get(),
                taskAttachmentDao = get(),
                caldavDao = get(),
                tagDataDao = get(),
                filterDao = get(),
                taskListMetadataDao = get(),
                vtodoCache = get(),
                json = get(),
            )
        }
    }

private fun purchaseModule(): Module =
    module {
        single {
            PurchaseEntitlement(
                dataDir = dataDir.path,
                encryption = get<KeyStoreEncryption>(),
                httpClientFactory = get(),
                serverEnvironment = get(),
                scope = get(),
                json = get(),
                syncAdapters = { get() },
            ).also { it.initialize() }
        }
        single<SubscriptionProvider> {
            EntitlementSubscriptionProvider(
                entitlement = get(),
                debugPro = get<TasksPreferences>().debugProFlow,
                googleTasksRequiresPro = true,
                verifyBeforeSync = true,
            )
        }
    }

private fun sseModule(): Module =
    module {
        single { SseTokenProvider(get()) } bind FcmTokenProvider::class
        single {
            SseClient(
                scope = get(),
                backgroundWork = get(),
                caldavDao = get(),
                encryption = get<KeyStoreEncryption>(),
                environment = get(),
                httpClientFactory = get<KtorClientFactory>(),
                token = { get<SseTokenProvider>().getToken() },
            )
        }
    }

private fun notificationsModule(): Module =
    module {
        single {
            NotificationActionHandler(
                scope = get(),
                taskDao = get(),
                alarmService = { get<AlarmService>() },
                taskCompleter = get(),
                notifier = { get<Notifier>() },
                taskRequests = get(),
            )
        }
        single {
            DesktopNotifier(
                taskDao = get(),
                notificationDao = get(),
                alarmDao = get(),
                refreshBroadcaster = get(),
                signalScheduler = { get<NotificationScheduler>().signal() },
                gatesOnPermission = { platform() == Platform.MAC },
                notificationsEnabled = {
                    get<TasksPreferences>().get(TasksPreferences.notificationsEnabled, true)
                },
                recordScreenCleared = {
                    get<TasksPreferences>().set(TasksPreferences.screenClearedAtShutdown, true)
                },
                takeScreenCleared = {
                    get<TasksPreferences>()
                        .getAndSet(TasksPreferences.screenClearedAtShutdown, false) == true
                },
                claimPlatformIds = {
                    val current = notificationSessionToken()
                    current != null && get<TasksPreferences>()
                        .getAndSet(TasksPreferences.notificationSession, current) == current
                },
                createBackend = {
                    val listener = get<NotificationActionHandler>()
                    when (platform()) {
                        Platform.LINUX -> NucleusLinuxNotifications.create(listener)
                        Platform.WINDOWS -> NucleusWindowsNotifications.create(listener)
                        Platform.MAC -> NucleusMacNotifications.create(listener)
                    }
                },
            )
        }
        factory<Notifier> { get<DesktopNotifier>() }
        factory<TaskCleanup> { DesktopCleanup(notifier = get<DesktopNotifier>()) }
        single {
            val alarmService = lazy { get<AlarmService>() }
            NotificationScheduler(
                alarmService = alarmService::value,
                trigger = { get<DesktopNotifier>().triggerNotifications(it) },
                hold = { get<DesktopNotifier>().hold() },
            )
        }
    }

private fun viewModelModule(): Module =
    module {
        viewModelOf(::BackupsViewModel)
    }
