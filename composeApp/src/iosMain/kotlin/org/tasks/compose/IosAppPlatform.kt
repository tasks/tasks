package org.tasks.compose

import androidx.compose.runtime.Composable
import org.tasks.extensions.openIosNotificationSettings
import org.tasks.extensions.restartIosApplication
import org.tasks.time.iosIs24HourFormat

object IosAppPlatform : AppPlatform {
    @Composable
    override fun is24HourFormat(): Boolean = iosIs24HourFormat()

    override fun openSystemNotificationSettings() = openIosNotificationSettings()

    override fun restartApplication() = restartIosApplication()
}
