package org.tasks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.koin.core.Koin
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.tasks.di.commonModule
import org.tasks.di.platformModule
import org.tasks.di.resetDirectories
import org.tasks.extensions.closeQuietly
import org.tasks.service.UpgradeState
import org.tasks.sync.SyncAdapters
import org.tasks.themes.TestTags

/**
 * The button at the top of the sidebar collapses it to the rail and expands it again. In the
 * rail it is the only control for that outside the task list pane. Runs the real [App] on an
 * empty local account.
 */
@OptIn(ExperimentalTestApi::class)
class SidebarToggleTest {
    private var koin: Koin? = null
    private var previousDataDir: String? = null

    @Before
    fun setUp() {
        previousDataDir = System.getProperty(DATA_DIR)
        System.setProperty(DATA_DIR, java.nio.file.Files.createTempDirectory("tasks-sidebar").toFile().absolutePath)
        resetDirectories()
        koin = startKoin { modules(commonModule, platformModule(), quietSyncAdapters) }.koin
        koin!!.get<UpgradeState>().ready()
    }

    @After
    fun tearDown() {
        // The database is left open: the view models of the finished test keep querying on the
        // main dispatcher, and a closed database under them failed the next test. It is a
        // throwaway temp directory.
        koin?.let { koin ->
            closeQuietly(TAG, "the scope") {
                runBlocking { koin.get<CoroutineScope>().coroutineContext.job.cancelAndJoin() }
            }
        }
        try {
            stopKoin()
        } finally {
            koin = null
            previousDataDir?.let { System.setProperty(DATA_DIR, it) } ?: System.clearProperty(DATA_DIR)
            resetDirectories()
        }
    }

    @Test
    fun theSidebarButtonCollapsesAndExpandsTheSidebar() = runApp(DpSize(1280.dp, 800.dp)) {
        onNodeWithTag(TestTags.SIDEBAR_TOGGLE).assertIsDisplayed()
        onNodeWithContentDescription(COLLAPSE).performClick()
        waitUntil(timeoutMillis = TIMEOUT) { exists(hasContentDescription(EXPAND)) }
        // Still there in the rail.
        onNodeWithContentDescription(EXPAND).assertIsDisplayed()
        onNodeWithContentDescription(EXPAND).performClick()
        waitUntil(timeoutMillis = TIMEOUT) { exists(hasContentDescription(COLLAPSE)) }
        onNodeWithContentDescription(COLLAPSE).assertIsDisplayed()
    }

    /** Starts the app in a window of [window], signs in without sync, then runs [block]. */
    private fun runApp(window: DpSize, block: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 2400, height = 1600) {
            setContent {
                val density = Density(1f)
                val real = LocalWindowInfo.current
                val px = with(density) { IntSize(window.width.roundToPx(), window.height.roundToPx()) }
                val info = object : WindowInfo by real {
                    override val containerSize: IntSize get() = px
                    override val containerDpSize: DpSize get() = window
                }
                CompositionLocalProvider(LocalDensity provides density, LocalWindowInfo provides info) {
                    Box(Modifier.requiredSize(window)) { App() }
                }
            }
            waitUntil(timeoutMillis = TIMEOUT) { exists(hasText("Continue without sync")) }
            onNodeWithText("Continue without sync").performClick()
            waitUntil(timeoutMillis = TIMEOUT) { exists(hasContentDescription(COLLAPSE)) }
            block()
        }

    private fun ComposeUiTest.exists(matcher: SemanticsMatcher) =
        onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()

    /** A sync still running when the test ends may meet a closed database; only that is ignored. */
    private val quietSyncAdapters = module {
        single {
            SyncAdapters(
                get(), get(), get(), { false }, get(), get(),
                Dispatchers.IO + CoroutineExceptionHandler { _, t ->
                    if (generateSequence(t) { it.cause }.none { it.isClosedDatabase() }) throw t
                },
            )
        }
    }

    private fun Throwable.isClosedDatabase() =
        (this is IllegalStateException && message == "Database is closed") ||
            (this is androidx.sqlite.SQLiteException && message?.contains("Connection pool is closed") == true)

    companion object {
        private const val DATA_DIR = "tasks.dataDir"
        private const val TAG = "SidebarToggleTest"
        private const val TIMEOUT = 20_000L
        private const val EXPAND = "Expand menu"
        private const val COLLAPSE = "Collapse menu"
    }
}
