package org.tasks.compose

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.tasks.TaskEditDestination
import org.tasks.compose.accounts.Platform
import org.tasks.compose.settings.SettingsDestination
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.Task
import org.tasks.filters.Filter

interface AppPlatform {
    @Composable
    fun DavPushPreference(account: CaldavAccount) {}

    @Composable
    fun is24HourFormat(): Boolean

    fun openSystemNotificationSettings()

    fun openApp(packageName: String) {}

    fun restartApplication()

    val isXrSupported: Boolean get() = false

    fun settingsPane(destination: SettingsDestination): (@Composable (Modifier) -> Unit)? = null

    fun hostsTaskEditor(destination: TaskEditDestination): Boolean = false

    fun taskEditPane(destination: TaskEditDestination): TaskEditPane? = null

    suspend fun createTask(filter: Filter?, title: String?): Task? = null

    fun taskListPane(): TaskListPane? = null

    val importing: StateFlow<Boolean>
        get() = notImporting

    @Composable
    fun importBackupLauncher(): (() -> Unit)? = null

    fun manageSubscriptionUrl(): String? = null

    @Composable
    fun showBackupWarning(): Boolean = false

    @Composable
    fun needsTermsConsent(): Boolean = false

    suspend fun acceptTermsOnWelcome() {}

    suspend fun acceptTerms() {}

    @Composable
    fun TermsOfServicePrompt(openUrl: (String) -> Unit) {}

    fun platformUrl(platform: Platform): String? = null

    @Composable
    fun TaskCompletionUndo(hostState: SnackbarHostState) {}

    @Composable
    fun drawerAddHandler(onFilterCreated: (Filter) -> Unit): ((requestCode: Int) -> Boolean)? = null

    @Composable
    fun homeScreenPins(): HomeScreenPins? = null

    @Composable
    fun ColorWheelDialog(
        initialColor: Int,
        onColorSelected: (Int) -> Unit,
        onCancel: () -> Unit,
        onDismiss: () -> Unit,
    ) {}

    @Composable
    fun filterSettingsLauncher(
        onSaved: (Filter) -> Unit,
        onDeleted: () -> Unit,
    ): ((Filter) -> Unit)? = null
}

interface HomeScreenPins {
    val canPinShortcut: Boolean
    val canPinWidget: Boolean

    suspend fun pinShortcut(filter: Filter, title: String, icon: String?, color: Int)

    fun pinWidget(filter: Filter, color: Int)
}

private val notImporting: StateFlow<Boolean> = MutableStateFlow(false)

interface TaskListPane {
    @Composable
    fun Content(filter: Filter, actions: TaskListPaneActions, showMenuButton: Boolean, modifier: Modifier)
}

class TaskListPaneActions(
    val onMenuClick: () -> Unit,
    val onSelectFilter: (Filter) -> Unit,
    val onOpenTask: (TaskEditDestination) -> Unit,
    val onBoardClick: () -> Unit,
    val onSearchClick: () -> Unit,
)

interface TaskEditPane {
    @Composable
    fun Content(
        filter: Filter?,
        onClose: () -> Unit,
        onOpenTask: (TaskEditDestination) -> Unit,
        onReady: () -> Unit,
        modifier: Modifier,
        backHandlerEnabled: Boolean,
    )
}
