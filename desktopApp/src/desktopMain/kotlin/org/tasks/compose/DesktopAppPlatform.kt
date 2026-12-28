package org.tasks.compose

import androidx.compose.runtime.Composable
import org.tasks.extensions.openDesktopNotificationSettings
import org.tasks.extensions.restartDesktopApplication
import org.tasks.time.desktopIs24HourFormat

object DesktopAppPlatform : AppPlatform {
    @Composable
    override fun is24HourFormat(): Boolean = desktopIs24HourFormat()

    override fun openSystemNotificationSettings() = openDesktopNotificationSettings()

    override fun restartApplication() = restartDesktopApplication()
}
