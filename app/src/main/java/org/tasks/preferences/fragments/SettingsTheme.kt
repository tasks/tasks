package org.tasks.preferences.fragments

import androidx.compose.runtime.Composable
import androidx.fragment.app.Fragment
import org.tasks.themes.TasksSettingsTheme
import org.tasks.themes.Theme

@Composable
fun Fragment.SettingsTheme(theme: Theme, content: @Composable () -> Unit) {
    TasksSettingsTheme(
        theme = theme.themeBase.index,
        primary = theme.themeColor.primaryColor,
        content = content,
    )
}
