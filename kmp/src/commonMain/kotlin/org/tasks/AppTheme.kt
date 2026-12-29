package org.tasks

import androidx.compose.runtime.Composable
import org.tasks.kmp.org.tasks.themes.ColorProvider
import org.tasks.preferences.LookAndFeelSettings
import org.tasks.themes.isDarkTheme

data class AppTheme(val theme: Int, val primary: Int)

@Composable
fun LookAndFeelSettings.appTheme(theme: Int = this.theme): AppTheme =
    AppTheme(
        theme = theme,
        primary = ColorProvider.getColor(themeColor, isDarkTheme(theme), adjust = true),
    )
