package org.tasks.compose.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

internal enum class SettingsListTap { Ignore, Confirm, Open }

internal fun settingsListTap(open: Any?, tapped: Any, unsavedChanges: Boolean): SettingsListTap =
    when {
        open == tapped -> SettingsListTap.Ignore
        unsavedChanges -> SettingsListTap.Confirm
        else -> SettingsListTap.Open
    }

@Composable
internal fun ReportUnsavedChanges(hasChanges: Boolean, onUnsavedChanges: (Boolean) -> Unit) {
    DisposableEffect(hasChanges) {
        onUnsavedChanges(hasChanges)
        onDispose { onUnsavedChanges(false) }
    }
}
