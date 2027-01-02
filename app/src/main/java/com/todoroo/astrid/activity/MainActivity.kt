/*
 * Copyright (c) 2012 Todoroo Inc
 *
 * See the file "LICENSE" for the full license governing this code.
 */
package com.todoroo.astrid.activity

import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.color.DynamicColors
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.get
import org.tasks.PaywallRequests
import org.tasks.broadcast.RefreshEvents
import kotlinx.coroutines.runBlocking
import org.tasks.App
import org.tasks.AppTheme
import org.tasks.appTheme
import org.tasks.BuildConfig
import org.tasks.R
import org.tasks.auth.TasksServerEnvironment
import org.tasks.billing.Inventory
import org.tasks.compose.UPGRADING_SCREEN_DELAY_MS
import org.tasks.compose.UpgradingScreen
import org.tasks.extensions.Context.nightMode
import org.tasks.extensions.Context.openUri
import org.tasks.extensions.Context.toast
import org.tasks.extensions.broughtToFront
import org.tasks.extensions.flagsToString
import org.tasks.extensions.isFromHistory
import org.tasks.injection.upgradeState
import org.tasks.preferences.LookAndFeelSettings
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.themes.BaseTheme
import org.tasks.themes.TasksTheme
import org.tasks.themes.Theme
import org.tasks.themes.ThemeBase
import org.tasks.themes.dynamicPrimaryColor
import org.tasks.xr.XrContent
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {
    @Inject lateinit var theme: Theme
    @Inject lateinit var inventory: Inventory
    @Inject lateinit var tasksPreferences: TasksPreferences
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var serverEnvironment: TasksServerEnvironment
    @Inject lateinit var mainIntents: MainIntents

    private val launchViewModel: LaunchViewModel by viewModels()
    private var currentNightMode = 0
    private var currentPro = false
    private var paywallShowing = false
    private var actionMode: ActionMode? = null
    private var upgrading = false
    private var appReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        intent?.removeUntrustedExtras(this)
        upgrading = applicationContext.upgradeState.isUpgrading
        super.onCreate(if (upgrading) null else savedInstanceState)
        theme.themeBase.set(this)
        if (theme.themeBase.index != BaseTheme.BLACK && theme.themeBase.index != BaseTheme.WALLPAPER) {
            getTheme().applyStyle(R.style.AppSurface, true)
        }
        val splashScreen = installSplashScreen()
        logIntent("onCreate")
        if (savedInstanceState == null || upgrading) {
            intent?.let { mainIntents.request(it) }?.let { launchViewModel.request(it) }
        }
        if (upgrading) {
            showUpgrading(splashScreen)
        } else {
            if (savedInstanceState == null) {
                val giveUpAt = SystemClock.uptimeMillis() + STARTUP_SPLASH_MAX_MS
                splashScreen.setKeepOnScreenCondition {
                    !appReady && SystemClock.uptimeMillis() < giveUpAt
                }
            }
            setUpApp()
        }
    }

    private fun setUpApp() {
        currentNightMode = nightMode
        currentPro = inventory.hasPro
        enableTransparentEdgeToEdge()
        onBackPressedDispatcher.addCallback { finish() }
        setContent {
            XrContent {
                val currentEnv by tasksPreferences
                    .flow(TasksPreferences.serverEnvironment, TasksServerEnvironment.ENV_PRODUCTION)
                    .collectAsStateWithLifecycle(TasksServerEnvironment.ENV_PRODUCTION)
                App(
                    openUrl = { openUri(it) },
                    environments = serverEnvironment.environments,
                    currentEnvironment = currentEnv,
                    onSelectEnvironment = { env ->
                        lifecycleScope.launch { serverEnvironment.setEnvironment(env) }
                    },
                    onLaunchedTaskClosed = { finishIfOpenedForTask() },
                    onLaunchedTaskReplaced = {
                        intent.removeExtra(REMOVE_TASK)
                        intent.removeExtra(FINISH_AFFINITY)
                    },
                    onReady = { appReady = true },
                    onPaywallShowing = { paywallShowing = it },
                    initialLookAndFeel = remember { runBlocking { preferences.lookAndFeelSettings() } },
                    resolveTheme = { settings -> resolveTheme(settings) },
                )
            }
        }
        lifecycleScope.launch {
            launchViewModel.filterNotFound.collect { toast(R.string.shortcut_target_not_found) }
        }
        launchViewModel.start()
        lifecycleScope.launch {
            val refreshEvents = get<RefreshEvents>()
            get<PaywallRequests>().completed.collect {
                withTimeoutOrNull(PRO_CHANGE_TIMEOUT_MS) {
                    refreshEvents.refreshes
                        .onStart { emit(Unit) }
                        .first { inventory.hasPro != currentPro }
                }
                recreateIfProChanged()
            }
        }
    }

    @Composable
    private fun resolveTheme(settings: LookAndFeelSettings): AppTheme {
        val base = ThemeBase.getThemeBase(settings.theme, inventory).index
        val resolved = settings.appTheme(theme = base)
        return if (settings.dynamicColor && DynamicColors.isDynamicColorAvailable()) {
            resolved.copy(primary = remember { dynamicPrimaryColor() })
        } else {
            resolved
        }
    }

    override fun onNewIntent(intent: Intent) {
        intent.removeUntrustedExtras(this)
        super.onNewIntent(intent)
        setIntent(intent)
        logIntent("onNewIntent")
        mainIntents.request(intent)?.let {
            if (it.opensTask) {
                finishActionMode()
            }
            launchViewModel.request(it)
        }
    }

    private fun enableTransparentEdgeToEdge() {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT
            ),
            navigationBarStyle = if (theme.themeBase.isDarkTheme(this)) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
        )
    }

    private fun showUpgrading(splashScreen: SplashScreen) {
        Timber.i("Upgrade in progress")
        val upgradeState = applicationContext.upgradeState
        val revealAt = SystemClock.uptimeMillis() + UPGRADING_SCREEN_DELAY_MS
        splashScreen.setKeepOnScreenCondition {
            upgrading && SystemClock.uptimeMillis() < revealAt
        }
        setContent {
            TasksTheme(
                theme = theme.themeBase.index,
                primary = theme.themeColor.primaryColor,
            ) {
                UpgradingScreen(revealAfterMs = 0)
            }
        }
        lifecycleScope.launch {
            upgradeState.awaitReady("MainActivity")
            Timber.i("Upgrade complete, showing task list")
            upgrading = false
            setUpApp()
        }
    }

    private fun logIntent(caller: String) {
        if (BuildConfig.DEBUG) {
            Timber.d("""
                |$caller
                |**********
                |broughtToFront: ${intent.broughtToFront}
                |isFromHistory: ${intent.isFromHistory}
                |flags: ${intent.flagsToString}
                ${intent?.extras?.keySet()?.joinToString("\n") { "|$it: ${intent.extras?.get(it)}" } ?: "|NO EXTRAS"}
                |**********""".trimMargin()
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (upgrading) {
            return
        }
        if (currentNightMode != nightMode) {
            restartActivity()
        } else if (!paywallShowing) {
            recreateIfProChanged()
        }
    }

    private fun recreateIfProChanged() {
        if (currentPro != inventory.hasPro) {
            recreate()
        }
    }

    override fun onSupportActionModeStarted(mode: ActionMode) {
        super.onSupportActionModeStarted(mode)
        actionMode = mode
    }

    override fun onSupportActionModeFinished(mode: ActionMode) {
        super.onSupportActionModeFinished(mode)
        if (actionMode === mode) {
            actionMode = null
        }
    }

    fun finishActionMode() {
        actionMode?.finish()
        actionMode = null
    }

    fun restartActivity() {
        finish()
        startActivity(
            Intent(this, MainActivity::class.java),
            ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, android.R.anim.fade_out)
                .toBundle(),
        )
    }

    companion object {
        /** For indicating the new list screen should be launched at fragment setup time  */
        const val OPEN_FILTER = "open_filter" // $NON-NLS-1$
        const val LOAD_FILTER = "load_filter"
        const val CREATE_TASK = "open_task" // $NON-NLS-1$
        const val CREATE_SOURCE = "create_source"
        const val OPEN_TASK = "open_new_task" // $NON-NLS-1$
        const val REMOVE_TASK = "remove_task"
        const val FINISH_AFFINITY = "finish_affinity"
        const val OPEN_ADD_ACCOUNT = "open_add_account"
        const val OPEN_SETTINGS = "open_settings"
    }
}


private const val STARTUP_SPLASH_MAX_MS = 2_000L
private const val PRO_CHANGE_TIMEOUT_MS = 10_000L
