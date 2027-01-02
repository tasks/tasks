package org.tasks.compose

import org.tasks.preferences.PreferencesViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.livedata.observeAsState
import android.content.Context
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import org.tasks.LocalBroadcastManager
import org.tasks.tasklist.CompletionMessages
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import com.todoroo.astrid.activity.MainActivity
import org.tasks.dialogs.NewFilterDialog
import com.todoroo.astrid.adapter.SubheaderClickHandler
import org.tasks.filters.Filter
import org.tasks.filters.FilterProvider
import org.tasks.location.LocationPickerActivity
import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.tasks.R
import org.tasks.caldav.push.DavPushManager
import org.tasks.caldav.push.PushPreference
import org.tasks.data.entity.CaldavAccount
import org.tasks.TasksApplication.Companion.IS_GOOGLE_PLAY
import org.tasks.analytics.Firebase
import org.tasks.billing.Inventory
import org.tasks.compose.accounts.Platform
import org.tasks.files.FileHelper
import org.tasks.jobs.WorkManager
import org.tasks.preferences.Preferences
import org.tasks.preferences.TasksPreferences
import org.tasks.sync.SyncSource
import javax.inject.Singleton
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.Fragment
import androidx.fragment.compose.AndroidFragment
import com.todoroo.astrid.service.TaskCreator
import dagger.hilt.android.qualifiers.ApplicationContext
import org.tasks.TaskEditDestination
import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Task
import org.tasks.compose.settings.SettingsDestination
import org.tasks.extensions.Context.is24HourFormat
import org.tasks.preferences.fragments.Advanced
import org.tasks.preferences.fragments.Debug
import org.tasks.preferences.fragments.HelpAndFeedback
import org.tasks.preferences.fragments.NavigationDrawer
import org.tasks.preferences.fragments.TaskDefaults
import org.tasks.preferences.fragments.Notifications
import org.tasks.preferences.fragments.LookAndFeel
import org.tasks.preferences.fragments.Backups
import org.tasks.preferences.fragments.DateAndTime
import org.tasks.preferences.fragments.TaskEditPreferences
import org.tasks.preferences.fragments.TaskListPreferences
import org.tasks.preferences.fragments.Widgets
import javax.inject.Inject
import org.tasks.ShortcutManager
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_ACCOUNT
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_CALENDAR
import org.tasks.compose.settings.AndroidHomeScreenPins
import android.os.Parcelable
import com.todoroo.astrid.activity.TaskListFragment
import org.tasks.activities.FilterSettingsActivity
import org.tasks.activities.PlaceSettingsActivity
import org.tasks.filters.CaldavFilter
import org.tasks.filters.CustomFilter
import org.tasks.filters.PlaceFilter
import org.tasks.opentasks.OpenTasksListSettingsActivity
import org.tasks.preferences.DefaultFilterProvider
import timber.log.Timber
import kotlin.system.exitProcess
import org.tasks.xr.isXrSupported as deviceSupportsXr

@Singleton
class AndroidAppPlatform @Inject constructor(
    private val davPush: dagger.Lazy<DavPushManager>,
    @ApplicationContext private val context: Context,
    private val taskDao: TaskDao,
    private val taskCreator: TaskCreator,
    private val firebase: Firebase,
    private val tasksPreferences: TasksPreferences,
    private val preferences: Preferences,
    private val inventory: Inventory,
    private val workManager: WorkManager,
    private val localBroadcastManager: LocalBroadcastManager,
    private val completionMessages: CompletionMessages,
    private val taskScreens: TaskScreens,
    defaultFilterProvider: DefaultFilterProvider,
    shortcutManager: ShortcutManager,
) : AppPlatform {
    @Composable
    override fun DavPushPreference(account: CaldavAccount) = PushPreference(account, davPush.get())

    private val importingState = MutableStateFlow(false)

    private val homeScreenPins = AndroidHomeScreenPins(context, defaultFilterProvider, firebase, shortcutManager)

    @Composable
    override fun homeScreenPins(): HomeScreenPins = homeScreenPins

    @Composable
    override fun ColorWheelDialog(
        initialColor: Int,
        onColorSelected: (Int) -> Unit,
        onCancel: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        org.tasks.compose.ColorWheelDialog(
            initialColor = initialColor,
            onColorSelected = onColorSelected,
            onCancel = onCancel,
            onDismiss = onDismiss,
        )
    }

    @Composable
    override fun filterSettingsLauncher(
        onSaved: (Filter) -> Unit,
        onDeleted: () -> Unit,
    ): (Filter) -> Unit {
        val context = LocalContext.current
        val currentOnSaved by rememberUpdatedState(onSaved)
        val currentOnDeleted by rememberUpdatedState(onDeleted)
        val launcher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val data = result.data?.takeIf { result.resultCode == Activity.RESULT_OK }
            when (data?.action) {
                TaskListFragment.ACTION_DELETED -> currentOnDeleted()
                TaskListFragment.ACTION_RELOAD ->
                    IntentCompat.getParcelableExtra(data, MainActivity.OPEN_FILTER, Filter::class.java)
                        ?.let { currentOnSaved(it) }
            }
        }
        return remember(context, launcher) {
            { filter ->
                when (filter) {
                    is CustomFilter -> launcher.launch(
                        Intent(context, FilterSettingsActivity::class.java)
                            .putExtra(FilterSettingsActivity.TOKEN_FILTER, filter)
                    )
                    is PlaceFilter -> launcher.launch(
                        Intent(context, PlaceSettingsActivity::class.java)
                            .putExtra(PlaceSettingsActivity.EXTRA_PLACE, filter.place as Parcelable)
                    )
                    is CaldavFilter -> launcher.launch(
                        Intent(context, OpenTasksListSettingsActivity::class.java)
                            .putExtra(EXTRA_CALDAV_ACCOUNT, filter.account)
                            .putExtra(EXTRA_CALDAV_CALENDAR, filter.calendar)
                    )
                    else -> Unit
                }
            }
        }
    }

    override val importing: StateFlow<Boolean> = importingState.asStateFlow()

    @Composable
    override fun importBackupLauncher(): () -> Unit {
        val activity = LocalActivity.current as ComponentActivity
        val viewModel = hiltViewModel<ImportTasksViewModel>(viewModelStoreOwner = activity)
        val uri by viewModel.importUri.collectAsStateWithLifecycle()
        val state by viewModel.state.collectAsStateWithLifecycle()
        LaunchedEffect(state) {
            importingState.value = state !is ImportTasksViewModel.ImportState.Idle
        }
        val launcher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                viewModel.setImportUri(result.data?.data)
            }
        }
        uri?.let {
            ImportTasksDialog(uri = it, viewModel = viewModel, onFinished = { viewModel.reset() })
        }
        return {
            launcher.launch(FileHelper.newFilePickerIntent(activity, preferences.backupDirectory))
        }
    }

    override fun manageSubscriptionUrl(): String? =
        inventory.subscription.value
            ?.sku
            ?.takeIf { IS_GOOGLE_PLAY }
            ?.let { context.getString(R.string.manage_subscription_url, it) }

    @Composable
    override fun showBackupWarning(): Boolean {
        val activity = LocalActivity.current as ComponentActivity
        val viewModel = hiltViewModel<PreferencesViewModel>(viewModelStoreOwner = activity)
        LaunchedEffect(viewModel) { viewModel.updateBackups() }
        LifecycleResumeEffect(viewModel) {
            viewModel.updateBackups()
            onPauseOrDispose {}
        }
        val local by viewModel.lastBackup.observeAsState()
        val drive by viewModel.lastDriveBackup.observeAsState()
        val android by viewModel.lastAndroidBackup.observeAsState()
        return preferences.showBackupWarnings() &&
                (viewModel.usingPrivateStorage ||
                        viewModel.isStale(local) ||
                        (viewModel.isStale(drive) && viewModel.isStale(android)))
    }

    @Composable
    override fun needsTermsConsent(): Boolean {
        val accepted by tasksPreferences
            .flow(TasksPreferences.acceptedTosVersion, 0)
            .collectAsStateWithLifecycle(0)
        return accepted < firebase.getTosVersion()
    }

    override suspend fun acceptTermsOnWelcome() {
        if (IS_GOOGLE_PLAY) {
            firebase.logEvent(R.string.event_accept_tos)
            acceptTerms()
        }
    }

    override suspend fun acceptTerms() {
        tasksPreferences.set(TasksPreferences.acceptedTosVersion, firebase.getTosVersion())
    }

    @Composable
    override fun TermsOfServicePrompt(openUrl: (String) -> Unit) {
        val activity = LocalActivity.current
        val scope = rememberCoroutineScope()
        val current = remember { firebase.getTosVersion() }
        val accepted by tasksPreferences
            .flow(TasksPreferences.acceptedTosVersion, 0)
            .collectAsStateWithLifecycle(current)
        if (accepted < current && (IS_GOOGLE_PLAY || inventory.hasTasksAccount)) {
            TosUpdateDialog(
                isUpdate = accepted > 0,
                onAccept = {
                    scope.launch {
                        firebase.logEvent(R.string.event_accept_tos_update)
                        acceptTerms()
                        workManager.sync(SyncSource.ACCOUNT_ADDED)
                    }
                },
                onExit = { activity?.finish() },
                openUrl = openUrl,
            )
        }
    }

    @Composable
    override fun TaskCompletionUndo(hostState: SnackbarHostState) {
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val undoLabel = stringResource(R.string.DLG_undo)
        LaunchedEffect(hostState, lifecycle) {
            localBroadcastManager.taskCompletions
                .flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
                .collectLatest { intent ->
                    val message = completionMessages.create(context, intent) ?: return@collectLatest
                    val result = hostState.showSnackbar(
                        message = message.text,
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        withContext(NonCancellable) { message.undo() }
                    }
                }
        }
    }

    @Composable
    override fun drawerAddHandler(onFilterCreated: (Filter) -> Unit): (Int) -> Boolean {
        val activity = LocalActivity.current as FragmentActivity
        val currentOnFilterCreated by rememberUpdatedState(onFilterCreated)
        val onResult: (ActivityResult) -> Unit = { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data
                    ?.let { IntentCompat.getParcelableExtra(it, MainActivity.OPEN_FILTER, Filter::class.java) }
                    ?.let(currentOnFilterCreated)
            }
        }
        val newPlace = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult(), onResult)
        val newFilter = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult(), onResult)
        DisposableEffect(activity) {
            val fragments = activity.supportFragmentManager
            fragments.setFragmentResultListener(NewFilterDialog.REQUEST_KEY, activity) { _, result ->
                NewFilterDialog.filterSettingsIntent(result)?.let(newFilter::launch)
            }
            onDispose { fragments.clearFragmentResultListener(NewFilterDialog.REQUEST_KEY) }
        }
        return { requestCode ->
            when (requestCode) {
                FilterProvider.REQUEST_NEW_FILTER -> {
                    NewFilterDialog.newFilterDialog().show(
                        activity.supportFragmentManager,
                        SubheaderClickHandler.FRAG_TAG_NEW_FILTER,
                    )
                    true
                }
                FilterProvider.REQUEST_NEW_PLACE -> {
                    newPlace.launch(Intent(activity, LocationPickerActivity::class.java))
                    true
                }
                else -> false
            }
        }
    }

    override fun platformUrl(platform: Platform): String? = when (platform) {
        Platform.DAVX5 -> context.getString(R.string.url_davx5)
        else -> null
    }

    @Composable
    override fun is24HourFormat(): Boolean = LocalContext.current.is24HourFormat

    override fun openSystemNotificationSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    override fun openApp(packageName: String) {
        context.packageManager
            .getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?.let(context::startActivity)
    }

    override fun restartApplication() {
        exitProcess(0)
    }

    override val isXrSupported: Boolean get() = deviceSupportsXr(context)

    override fun settingsPane(destination: SettingsDestination) = when (destination) {
        SettingsDestination.TaskList -> fragmentPane(TaskListPreferences::class.java)
        SettingsDestination.TaskEdit -> fragmentPane(TaskEditPreferences::class.java)
        SettingsDestination.DateAndTime -> fragmentPane(DateAndTime::class.java)
        SettingsDestination.Backups -> fragmentPane(Backups::class.java)
        SettingsDestination.Widgets -> fragmentPane(Widgets::class.java)
        SettingsDestination.Advanced -> fragmentPane(Advanced::class.java)
        SettingsDestination.LookAndFeel -> fragmentPane(LookAndFeel::class.java)
        SettingsDestination.Notifications -> fragmentPane(Notifications::class.java)
        SettingsDestination.TaskDefaults -> fragmentPane(TaskDefaults::class.java)
        SettingsDestination.NavigationDrawer -> fragmentPane(NavigationDrawer::class.java)
        SettingsDestination.HelpAndFeedback -> fragmentPane(HelpAndFeedback::class.java)
        SettingsDestination.Debug -> fragmentPane(Debug::class.java)
        else -> null
    }

    override suspend fun createTask(filter: Filter?, title: String?): Task? =
        try {
            taskCreator.createWithValues(filter, title, parseTitle = false)
        } catch (e: IllegalArgumentException) {
            Timber.e(e)
            null
        }

    override fun hostsTaskEditor(destination: TaskEditDestination): Boolean =
        !taskScreens.useNewEditor(destination)

    override fun taskEditPane(destination: TaskEditDestination): TaskEditPane =
        ClassicTaskEditPane(destination, taskDao, taskCreator)

    override fun taskListPane(): TaskListPane? =
        if (taskScreens.useNewTaskList) null else ClassicTaskListPane()

    private fun fragmentPane(fragment: Class<out Fragment>): @Composable (Modifier) -> Unit =
        { modifier -> AndroidFragment(clazz = fragment, modifier = modifier) }
}
