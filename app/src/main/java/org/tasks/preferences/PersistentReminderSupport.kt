package org.tasks.preferences

import android.app.AppOpsManager
import android.content.Context
import android.os.Build

internal class PersistentReminderSupport(private val context: Context) {

    @Suppress("DEPRECATION")
    fun isAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return true
        }

        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
        return try {
            appOps.unsafeCheckOpNoThrow(
                EXEMPTION_OP, context.applicationInfo.uid, context.packageName,
            ) == AppOpsManager.MODE_ALLOWED
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        private const val EXEMPTION_OP = "android:system_exempt_from_dismissible_notifications"
    }
}
