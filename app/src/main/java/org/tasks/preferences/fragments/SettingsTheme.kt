package org.tasks.preferences.fragments

import androidx.compose.runtime.Composable
import androidx.fragment.app.Fragment
import com.todoroo.astrid.activity.MainActivity
import org.tasks.themes.TasksSettingsTheme
import org.tasks.themes.TasksTheme
import org.tasks.themes.Theme

@Composable
fun Fragment.SettingsTheme(theme: Theme, content: @Composable () -> Unit) {
    val index = theme.themeBase.index
    val primary = theme.themeColor.primaryColor
    if (activity is MainActivity) {
        TasksTheme(theme = index, primary = primary, content = content)
    } else {
        TasksSettingsTheme(theme = index, primary = primary, content = content)
    }
}
