package org.tasks

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.LocaleManagerCompat
import androidx.core.os.ConfigurationCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.coroutineScope
import androidx.work.Configuration
import com.todoroo.andlib.utility.AndroidUtilities.atLeastAndroid15
import com.todoroo.andlib.utility.AndroidUtilities.atLeastR
import com.todoroo.astrid.service.Upgrader
import dagger.Lazy
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tasks.analytics.Firebase
import org.tasks.billing.Inventory
import org.tasks.caldav.CaldavClient
import org.tasks.data.dao.DirtyDao
import org.tasks.fcm.PushTokenManager
import org.tasks.injection.startKoinOverHilt
import org.tasks.jobs.WorkManager
import org.tasks.location.LocationService
import org.tasks.notifications.NotificationManager.Companion.createMiscellaneousNotificationChannel
import org.tasks.opentasks.OpenTaskContentObserver
import org.tasks.pebble.PebbleService
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.receivers.ExternalRefreshWork
import org.tasks.scheduling.NotificationSchedulerWork
import org.tasks.service.UpgradeState
import org.tasks.sync.SyncAdapters
import org.tasks.sync.SyncSource
import org.tasks.themes.ThemeBase
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class TasksApplication : Application(), Configuration.Provider {

    @Inject @ApplicationContext lateinit var context: Context
    @Inject lateinit var preferences: Preferences
    @Inject lateinit var tasksPreferences: TasksPreferences
    @Inject lateinit var buildSetup: BuildSetup
    @Inject lateinit var inventory: Inventory
    @Inject lateinit var foregroundActivity: ForegroundActivity
    @Inject lateinit var localBroadcastManager: LocalBroadcastManager
    @Inject lateinit var upgrader: Lazy<Upgrader>
    @Inject lateinit var upgradeState: UpgradeState
    @Inject lateinit var workManager: Lazy<WorkManager>
    @Inject lateinit var locationService: Lazy<LocationService>
    @Inject lateinit var contentObserver: Lazy<OpenTaskContentObserver>
    @Inject lateinit var syncAdapters: Lazy<SyncAdapters>
    @Inject lateinit var dirtyDao: Lazy<DirtyDao>
    @Inject lateinit var firebase: Firebase
    @Inject lateinit var pebbleService: PebbleService
    @Inject lateinit var pushTokenManager: Lazy<PushTokenManager>

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(foregroundActivity)
        startKoinOverHilt()
        syncComposeResourceLocale()
        buildSetup.setup()
        val defaultExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Timber.e(throwable, "Uncaught exception in thread $thread")
            defaultExceptionHandler?.uncaughtException(thread, throwable) ?: throw throwable
        }
        upgrade()
        createMiscellaneousNotificationChannel()
        ThemeBase.getThemeBase(preferences, inventory, null).setDefaultNightMode()
        localBroadcastManager.registerRefreshReceiver(RefreshBroadcastReceiver())
        scope.launch { inventory.subscription.collect { firebase.setSku(it?.sku) } }
        backgroundWork()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onResume(owner: LifecycleOwner) {
                    Timber.d("Application.onResume")
                    localBroadcastManager.broadcastRefresh()
                    if (currentTimeMillis() - preferences.lastSync > TimeUnit.MINUTES.toMillis(5)) {
                        syncAdapters.get().sync(SyncSource.APP_RESUME)
                    }
                }

                override fun onPause(owner: LifecycleOwner) {
                    Timber.d("Application.onPause")
                    owner.lifecycle.coroutineScope.launch {
                        if (dirtyDao.get().hasDirtyTasks().first()) {
                            workManager.get().sync(SyncSource.APP_BACKGROUND)
                        }
                    }
                }
            }
        )
    }

    private fun upgrade() {
        val lastVersion = preferences.lastSetVersion
        val currentVersion = BuildConfig.VERSION_CODE
        Timber.i("Astrid Startup. %s => %s", lastVersion, currentVersion)
        if (atLeastR()) {
            scope.launch {
                val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
                val exitReasons = activityManager.getHistoricalProcessExitReasons(null, 0, 1)
                logExitReasons(exitReasons)
            }
        }
        if (atLeastAndroid15()) {
            val activityManager = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            activityManager.addApplicationStartInfoCompletionListener(mainExecutor) { startInfo ->
                Timber.d("Application was force stopped: ${startInfo.wasForceStopped()}")
            }
        }

        val upgrading = lastVersion != currentVersion
        upgradeState.launch(scope, upgrading) {
            tasksPreferences.resetSyncState()
            if (upgrading) {
                upgrader.get().upgrade(lastVersion, currentVersion)
                preferences.setDefaults()
                localBroadcastManager.broadcastRefresh()
            }
        }
    }

    private fun syncComposeResourceLocale() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return
        }
        LocaleManagerCompat.getApplicationLocales(this)[0]?.let {
            if (Locale.getDefault() != it) {
                Locale.setDefault(it)
            }
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private fun sync(activity: Activity) {
                val locale =
                    ConfigurationCompat.getLocales(activity.resources.configuration)[0] ?: return
                if (Locale.getDefault() != locale) {
                    Locale.setDefault(locale)
                }
            }

            override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) =
                sync(activity)

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) =
                sync(activity)

            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun backgroundWork() = scope.launch {
        upgradeState.awaitReady("backgroundWork")
        Timber.d("Starting background work")
        withContext(Dispatchers.Main) {
            firebase.registerPrefChangeListener()
        }
        inventory.updateTasksAccount()
        NotificationSchedulerWork.enqueueWork(context)
        workManager.get().apply {
            scheduleBackup()
            scheduleConfigRefresh()
            updatePurchases()
            scheduleRefresh()
            scheduleBlogFeedCheck()
        }
        OpenTaskContentObserver.registerObserver(context, contentObserver.get())
        locationService.get().registerAllGeofences()
        CaldavClient.registerFactories()
        pushTokenManager.get().registerTokenForAllAccounts()
        pebbleService.register()
        Timber.d("Background work started")
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(
                EntryPointAccessors
                    .fromApplication(this, WorkerFactoryEntryPoint::class.java)
                    .workerFactory
            )
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.INFO)
            .build()

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkerFactoryEntryPoint {
        val workerFactory: HiltWorkerFactory
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Timber.w("onTrimMemory: ${level.toTrimLevelString()}")
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)

        localBroadcastManager.reconfigureWidgets()
    }

    private class RefreshBroadcastReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            ExternalRefreshWork.enqueueWork(context)
        }
    }

    companion object {
        @Suppress("KotlinConstantConditions", "SimplifyBooleanWithConstants")
        const val IS_GOOGLE_PLAY = BuildConfig.FLAVOR == "googleplay"
        @Suppress("KotlinConstantConditions", "SimplifyBooleanWithConstants")
        const val IS_GENERIC = BuildConfig.FLAVOR == "generic"
    }
}

@RequiresApi(Build.VERSION_CODES.R)
private fun logExitReasons(exitReasons: List<ApplicationExitInfo>) {
    exitReasons.forEach { info ->
        Timber.i("""
            Exit reason: ${info.reason.toReasonString()}
            Description: ${info.description}
            Timestamp: ${info.timestamp}
            Process: ${info.processName}
            PSS: ${info.pss}
            RSS: ${info.rss}
            Importance: ${info.importance}
            Status: ${info.status}
            Trace: ${info.traceInputStream?.bufferedReader()?.readText()}
        """.trimIndent())
    }
}

@Suppress("DEPRECATION")
private fun Int.toTrimLevelString() = when (this) {
    ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "COMPLETE"
    ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "MODERATE"
    ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "BACKGROUND"
    ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "UI_HIDDEN"
    ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "RUNNING_CRITICAL"
    ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "RUNNING_LOW"
    ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "RUNNING_MODERATE"
    else -> "UNKNOWN($this)"
}

private fun Int.toReasonString() = when (this) {
    ApplicationExitInfo.REASON_ANR -> "ANR"
    ApplicationExitInfo.REASON_CRASH -> "CRASH"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
    ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
    ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
    ApplicationExitInfo.REASON_OTHER -> "OTHER"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
    ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
    ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
    else -> "UNKNOWN($this)"
}
