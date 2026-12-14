package org.tasks.notifications

import android.app.Notification
import android.content.Context
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationManagerCompat.InterruptionFilter
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.Executors.newSingleThreadExecutor
import javax.inject.Inject

class ThrottledNotificationManager @Inject constructor(
        @ApplicationContext val context: Context
) {
    private val notificationManagerCompat = NotificationManagerCompat.from(context)
    private val executor = newSingleThreadExecutor()
    private val throttle = Throttle(NOTIFICATIONS_PER_SECOND, executor = executor, tag = "NOTIFY")

    @InterruptionFilter
    val currentInterruptionFilter: Int
        get() = notificationManagerCompat.currentInterruptionFilter

    fun cancel(id: Int) {
        executor.execute {
            notificationManagerCompat.cancel(id)
        }
    }

    @RequiresPermission(android.Manifest.permission.POST_NOTIFICATIONS)
    fun notify(id: Int, notification: Notification) {
        throttle.run {
            notificationManagerCompat.notify(id, notification)
        }
    }

    @RequiresPermission(android.Manifest.permission.POST_NOTIFICATIONS)
    fun update(id: Int, builder: NotificationCompat.Builder) {
        throttle.run {
            updateIfActive(id, builder)
        }
    }

    @RequiresPermission(android.Manifest.permission.POST_NOTIFICATIONS)
    private fun updateIfActive(id: Int, builder: NotificationCompat.Builder) {
        // A reminder can be dismissed or replaced while waiting in the queue.
        val current = notificationManagerCompat.activeNotifications
            .firstOrNull { it.id == id && it.tag == null }?.notification ?: return
        val updated = builder
            .setGroup(current.group)
            .setDeleteIntent(current.deleteIntent)
            .setOnlyAlertOnce(true)
            .build()
        if (updated.`when` != current.`when`) return
        val preserved = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR or
                Notification.FLAG_LOCAL_ONLY
        updated.flags = updated.flags or (current.flags and preserved)
        notificationManagerCompat.notify(id, updated)
    }

    fun pause(millis: Long) = throttle.pause(millis)

    companion object {
        private const val NOTIFICATIONS_PER_SECOND = 4
    }
}