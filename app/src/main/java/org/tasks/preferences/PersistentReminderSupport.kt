package org.tasks.preferences

import android.app.AppOpsManager
import android.content.Context
import android.os.Build

internal class PersistentReminderSupport(private val context: Context) {

    @Suppress("DEPRECATION")
    fun isAvailable(): Boolean? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return true
        }

        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return null
        val mode = try {
            appOps.unsafeCheckOpNoThrow(EXEMPTION_OP, context.applicationInfo.uid, context.packageName)
        } catch (_: IllegalArgumentException) {
            return null
        } catch (_: SecurityException) {
            return null
        }

        return when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_DEFAULT -> false
            else -> null
        }
    }

    companion object {
        private const val EXEMPTION_OP = "android:system_exempt_from_dismissible_notifications"
    }
}
