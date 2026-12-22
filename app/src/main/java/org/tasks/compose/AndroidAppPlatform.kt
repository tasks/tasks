package org.tasks.compose

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import dagger.hilt.android.qualifiers.ApplicationContext
import org.tasks.extensions.Context.is24HourFormat
import javax.inject.Inject
import kotlin.system.exitProcess
import org.tasks.xr.isXrSupported as deviceSupportsXr

class AndroidAppPlatform @Inject constructor(
    @ApplicationContext private val context: Context,
) : AppPlatform {
    @Composable
    override fun is24HourFormat(): Boolean = LocalContext.current.is24HourFormat

    override fun openSystemNotificationSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    override fun restartApplication() {
        exitProcess(0)
    }

    override val isXrSupported: Boolean get() = deviceSupportsXr(context)
}
