package org.tasks.di

import com.todoroo.astrid.alarms.AlarmService
import com.todoroo.astrid.repeats.RepeatTaskHelper
import com.todoroo.astrid.timers.TimerPlugin
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.koin.core.Koin
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.definition.Kind
import org.tasks.api.ApiQueryEngine
import org.tasks.api.ApiWriter
import org.tasks.auth.SignInHandler
import org.tasks.auth.TasksServerEnvironment
import org.tasks.billing.GitHubSponsorClient
import org.tasks.caldav.CaldavSynchronizer
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.caldav.VtodoCache
import org.tasks.caldav.iCalendar
import org.tasks.caldav.metadata.TagMetadataActivation
import org.tasks.caldav.metadata.TagMetadataEditor
import org.tasks.caldav.metadata.TagMetadataSync
import org.tasks.compose.chips.ChipDataProvider
import org.tasks.data.NewListAccounts
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.SubtaskTreeWriter
import org.tasks.data.TaskMover
import org.tasks.data.TaskSaver
import org.tasks.data.TasksNewListAccounts
import org.tasks.data.db.Database
import org.tasks.etebase.EtebaseSynchronizer
import org.tasks.extensions.closeQuietly
import org.tasks.filters.CaldavListCache
import org.tasks.filters.FilterPreferenceCodec
import org.tasks.filters.FilterProvider
import org.tasks.filters.FilterSearch
import org.tasks.jobs.BackgroundWork
import org.tasks.jobs.RefreshScheduler
import org.tasks.notifications.DesktopNotifier
import org.tasks.notifications.NotificationActionHandler
import org.tasks.notifications.NotificationScheduler
import org.tasks.notifications.Notifier
import org.tasks.preferences.DataStoreQueryPreferences
import org.tasks.preferences.InstallId
import org.tasks.preferences.QueryPreferences
import org.tasks.service.DesktopCleanup
import org.tasks.service.TaskCleanup
import org.tasks.service.TaskCompleter
import org.tasks.service.TaskDeleter
import org.tasks.service.TaskMigrator
import org.tasks.service.UpgradeState
import org.tasks.tasklist.HeaderFormatter

class DesktopWiringTest {
    private var koin: Koin? = null
    private var previousDataDir: String? = null

    @Before
    fun setUp() {
        previousDataDir = System.getProperty(DATA_DIR)
        System.setProperty(DATA_DIR, createTempDirectory().absolutePath)
        resetDirectories()
    }

    @After
    fun tearDown() {
        koin?.let { koin ->
            closeQuietly(TAG, "the scope") {
                runBlocking { koin.get<CoroutineScope>().coroutineContext.job.cancelAndJoin() }
            }
            closeQuietly(TAG, "the database") { koin.get<Database>().close() }
        }

        try {
            stopKoin()
        } finally {
            koin = null
            previousDataDir
                ?.let { System.setProperty(DATA_DIR, it) }
                ?: System.clearProperty(DATA_DIR)
            resetDirectories()
        }
    }

    @Test
    fun theDataDirectoryFollowsTheProperty() {
        assertEquals(System.getProperty(DATA_DIR), dataDir.absolutePath)
    }

    @Test
    fun resolvesNotificationGraph() {
        val koin = start()

        val notifier = koin.get<DesktopNotifier>()
        assertSame(notifier, koin.get<Notifier>())
        koin.get<NotificationScheduler>()
        koin.get<NotificationActionHandler>()

        assertNotSame(koin.get<AlarmService>(), koin.get<AlarmService>())
    }

    @Test
    fun deletingATaskGoesThroughTheNotifier() {
        val koin = start()

        assertTrue(koin.get<TaskCleanup>() is DesktopCleanup)
    }

    @Test
    fun theSchedulerAndTheNotifierAreSingletons() {
        val koin = start()

        assertSame(koin.get<NotificationScheduler>(), koin.get<NotificationScheduler>())
        assertSame(koin.get<DesktopNotifier>(), koin.get<DesktopNotifier>())
        assertSame(koin.get<NotificationActionHandler>(), koin.get<NotificationActionHandler>())
    }

    @Test
    fun resolvesRefreshGraph() {
        val koin = start()

        koin.get<BackgroundWork>()
        assertSame(koin.get<RefreshScheduler>(), koin.get<RefreshScheduler>())
    }

    @Test
    fun resolvesSignInHandler() {
        val koin = start()

        koin.get<SignInHandler>()
    }

    @Test
    fun theGitHubSponsorClientIsASingleton() {
        val koin = start()

        assertSame(koin.get<GitHubSponsorClient>(), koin.get<GitHubSponsorClient>())
    }

    @Test
    fun kmpSingletonsAreShared() {
        val koin = start()

        assertSame(koin.get<VtodoCache>(), koin.get<VtodoCache>())
        assertSame(koin.get<TasksServerEnvironment>(), koin.get<TasksServerEnvironment>())
        assertSame(koin.get<TaskSaver>(), koin.get<TaskSaver>())
        assertSame(koin.get<FilterPreferenceCodec>(), koin.get<FilterPreferenceCodec>())
        assertSame(koin.get<InstallId>(), koin.get<InstallId>())
        assertSame(koin.get<SubtaskTreeRegistry>(), koin.get<SubtaskTreeRegistry>())
        assertSame(koin.get<UpgradeState>(), koin.get<UpgradeState>())
        assertSame(koin.get<ApiQueryEngine>(), koin.get<ApiQueryEngine>())
        assertSame(koin.get<TagMetadataSync>(), koin.get<TagMetadataSync>())
        assertSame(koin.get<TasksAccountDataRepository>(), koin.get<TasksAccountDataRepository>())
        assertSame(koin.get<ApiWriter>(), koin.get<ApiWriter>())
        assertSame(koin.get<QueryPreferences>(), koin.get<QueryPreferences>())
    }

    @Test
    fun kmpFactoriesAreFresh() {
        val koin = start()

        assertNotSame(koin.get<TimerPlugin>(), koin.get<TimerPlugin>())
        assertNotSame(koin.get<TaskMover>(), koin.get<TaskMover>())
        assertNotSame(koin.get<TaskMigrator>(), koin.get<TaskMigrator>())
        assertNotSame(koin.get<TaskDeleter>(), koin.get<TaskDeleter>())
        assertNotSame(koin.get<SubtaskTreeWriter>(), koin.get<SubtaskTreeWriter>())
        assertNotSame(koin.get<iCalendar>(), koin.get<iCalendar>())
        assertNotSame(koin.get<EtebaseSynchronizer>(), koin.get<EtebaseSynchronizer>())
        assertNotSame(koin.get<CaldavSynchronizer>(), koin.get<CaldavSynchronizer>())
        assertNotSame(koin.get<TaskCompleter>(), koin.get<TaskCompleter>())
        assertNotSame(koin.get<RepeatTaskHelper>(), koin.get<RepeatTaskHelper>())
        assertNotSame(koin.get<FilterProvider>(), koin.get<FilterProvider>())
        assertNotSame(koin.get<FilterSearch>(), koin.get<FilterSearch>())
        assertNotSame(koin.get<NewListAccounts>(), koin.get<NewListAccounts>())
    }

    @Test
    fun kmpInterfacesResolveToTheirImplementations() {
        val koin = start()

        assertTrue(koin.get<QueryPreferences>() is DataStoreQueryPreferences)
        assertTrue(koin.get<NewListAccounts>() is TasksNewListAccounts)
        assertSame(koin.get<TagMetadataSync>(), koin.get<TagMetadataActivation>())
        assertSame(koin.get<TagMetadataSync>(), koin.get<TagMetadataEditor>())
    }

    @Test
    fun kmpSingletonsThatCollectInTheBackgroundAreDeclaredAsSingletons() {
        val koin = start()

        assertEquals(Kind.Singleton, koin.kindOf(CaldavListCache::class))
        assertEquals(Kind.Singleton, koin.kindOf(ChipDataProvider::class))
        assertEquals(Kind.Singleton, koin.kindOf(HeaderFormatter::class))
    }

    private fun start(): Koin =
        startKoin { modules(commonModule, platformModule()) }.koin.also { koin = it }

    @OptIn(KoinInternalApi::class)
    private fun Koin.kindOf(type: KClass<*>): Kind =
        instanceRegistry.instances.values
            .map { it.beanDefinition }
            .distinct()
            .single { it.primaryType == type }
            .kind

    private fun createTempDirectory() =
        java.nio.file.Files.createTempDirectory("tasks-di-test").toFile()
            .also { it.deleteOnExit() }

    companion object {
        private const val DATA_DIR = "tasks.dataDir"

        private const val TAG = "DesktopWiringTest"
    }
}
