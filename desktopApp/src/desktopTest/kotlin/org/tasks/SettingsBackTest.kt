package org.tasks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import java.awt.KeyboardFocusManager
import java.awt.event.KeyEvent

/**
 * After Settings (and a page in it) and back, the task list pane stayed empty: no title, no
 * tasks, no toolbar with the menu button, while "No task selected" was still shown.
 *
 * The window opens with one pane and is then widened, as a desktop window does while it is
 * placed and maximised. That switch left a stale one pane scene behind in NavDisplay, and the
 * next pop back to the list handed the task list entry to it. Runs the real [App] on an empty
 * local account.
 */
@OptIn(ExperimentalTestApi::class)
class SettingsBackTest {
    private var koin: Koin? = null
    private var previousDataDir: String? = null

    @Before
    fun setUp() {
        previousDataDir = System.getProperty(DATA_DIR)
        System.setProperty(DATA_DIR, java.nio.file.Files.createTempDirectory("tasks-settings-back").toFile().absolutePath)
        resetDirectories()
        koin = startKoin { modules(commonModule, platformModule(), quietSyncAdapters) }.koin
        koin!!.get<UpgradeState>().ready()
    }

    @After
    fun tearDown() {
        // The database is left open: the task list and list picker view models of the finished
        // test keep querying on the main dispatcher, and with the database closed under them
        // their "Database is closed" surfaced in the next test. It is a throwaway temp directory.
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
    fun settingsAndBackAt1280x800() = settingsAndBack(DpSize(1280.dp, 800.dp), scale = 1f)

    @Test
    fun settingsAndBackAt1500x1000Scale15() = settingsAndBack(DpSize(1000.dp, 667.dp), scale = 1.5f)

    @Test
    fun settingsAndBackAt1000x700() = settingsAndBack(DpSize(1000.dp, 700.dp), scale = 1f)

    /** A 3:2 laptop screen, 2256x1504 at 150%, maximised. */
    @Test
    fun settingsAndBackAt3by2Scale15() = settingsAndBack(DpSize(1504.dp, 955.dp), scale = 1.5f)

    @Test
    fun settingsAndBackAt3by2Scale2() = settingsAndBack(DpSize(1128.dp, 716.dp), scale = 2f)

    /** The pages without a desktop version ("under construction") must not break going back. */
    @Test
    fun everyUnderConstructionPageGoesBackToTheList() = runApp(DpSize(1280.dp, 800.dp), scale = 1f) {
        for (page in UNDER_CONSTRUCTION) {
            openSettings()
            openPage(page)
            leaveSettings()
            assertTaskListIsBack("after $page")
        }
    }

    /** With one pane, Escape leaves Search: the list detail scene does not pop it by itself. */
    @Test
    fun escapeClosesSearchInOnePane() = runApp(START, scale = 1f) {
        onNodeWithContentDescription(SEARCH).performClick()
        waitUntil(timeoutMillis = TIMEOUT) { !exists(hasContentDescription(SETTINGS)) }
        pressEscape()
        waitForIdle()
        assertTaskListIsBack("after Search")
    }

    private fun settingsAndBack(window: DpSize, scale: Float) = runApp(window, scale) {
        openSettings()
        openPage("Navigation drawer")
        openPage("Advanced")
        leaveSettings()
        assertTaskListIsBack("after Settings")
        // Twice, and through a plain Settings visit as well.
        openSettings()
        leaveSettings()
        assertTaskListIsBack("after the second visit")
    }

    /**
     * Starts the app in a window of [START] (one pane), signs in without sync, then widens the
     * window to [window] before [block] runs.
     */
    private fun runApp(window: DpSize, scale: Float, block: ComposeUiTest.() -> Unit) =
        runDesktopComposeUiTest(width = 2400, height = 1600) {
            var size by mutableStateOf(START)
            setContent {
                val density = Density(scale)
                val real = LocalWindowInfo.current
                val px = with(density) { IntSize(size.width.roundToPx(), size.height.roundToPx()) }
                val info = object : WindowInfo by real {
                    override val containerSize: IntSize get() = px
                    override val containerDpSize: DpSize get() = size
                }
                CompositionLocalProvider(LocalDensity provides density, LocalWindowInfo provides info) {
                    Box(Modifier.requiredSize(size)) { App() }
                }
            }
            waitUntil(timeoutMillis = TIMEOUT) { exists(hasText("Continue without sync")) }
            onNodeWithText("Continue without sync").performClick()
            waitUntil(timeoutMillis = TIMEOUT) { exists(hasContentDescription(MENU)) }
            size = window
            waitForIdle()
            assertTaskListIsBack("before Settings")
            block()
        }

    private fun ComposeUiTest.openSettings() {
        onNodeWithContentDescription(SETTINGS).performClick()
        waitUntil(timeoutMillis = TIMEOUT) { exists(hasText("App settings")) }
        onNodeWithText("App settings").performClick()
        waitUntil(timeoutMillis = TIMEOUT) { exists(hasText("Look and feel")) }
    }

    private fun ComposeUiTest.openPage(title: String) {
        onNodeWithText(title).performScrollTo().performClick()
        waitForIdle()
    }

    /** With the top-left arrow, as many times as it takes: one-pane settings show a page alone. */
    private fun ComposeUiTest.leaveSettings() {
        repeat(3) {
            if (!exists(hasText("Look and feel"))) return
            onAllNodesWithContentDescription(BACK).onFirst().performClick()
            waitForIdle()
        }
    }

    private fun ComposeUiTest.assertTaskListIsBack(step: String) {
        waitUntil(timeoutMillis = TIMEOUT) { exists(hasContentDescription(MENU)) && exists(hasContentDescription(SETTINGS)) }
        try {
            // The floating toolbar and the top bar both live in the task list pane.
            onNodeWithContentDescription(MENU).assertIsDisplayed()
            onNodeWithContentDescription(SETTINGS).assertIsDisplayed()
        } catch (e: AssertionError) {
            throw AssertionError("task list missing $step", e)
        }
    }

    /** The desktop back handler listens to Escape through AWT's focus manager, not Compose. */
    private fun pressEscape() {
        val source = javax.swing.JPanel()
        for (id in listOf(KeyEvent.KEY_PRESSED, KeyEvent.KEY_RELEASED)) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().dispatchEvent(
                KeyEvent(source, id, System.currentTimeMillis(), 0, KeyEvent.VK_ESCAPE, KeyEvent.CHAR_UNDEFINED),
            )
        }
    }

    private fun ComposeUiTest.exists(matcher: androidx.compose.ui.test.SemanticsMatcher) =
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
        private const val TAG = "SettingsBackTest"
        private const val TIMEOUT = 20_000L
        private val START = DpSize(800.dp, 600.dp)
        private const val MENU = "Navigation drawer"
        private const val SETTINGS = "Settings"
        private const val BACK = "Back"
        private const val SEARCH = "Search"
        private val UNDER_CONSTRUCTION = listOf(
            "Task list options",
            "Edit screen options",
            "Date and time",
            "Backups",
            "Advanced",
        )
    }
}
