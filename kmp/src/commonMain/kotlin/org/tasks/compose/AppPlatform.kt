package org.tasks.compose

import androidx.compose.runtime.Composable

interface AppPlatform {
    @Composable
    fun is24HourFormat(): Boolean

    fun openSystemNotificationSettings()

    fun restartApplication()

    val isXrSupported: Boolean get() = false
}
