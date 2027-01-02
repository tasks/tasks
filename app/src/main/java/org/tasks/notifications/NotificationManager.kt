package org.tasks.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.annotation.RequiresPermission
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat.InterruptionFilter
import androidx.core.os.ConfigurationCompat
import com.todoroo.andlib.utility.AndroidUtilities.atLeastTiramisu
import com.todoroo.andlib.utility.AndroidUtilities.preS
import com.todoroo.andlib.utility.AndroidUtilities.preUpsideDownCake
import com.todoroo.astrid.utility.Constants
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.R
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.NotificationDao
import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Alarm
import org.tasks.data.entity.Notification
import org.tasks.filters.NotificationsFilter
import org.tasks.filters.TimerFilter
import org.tasks.intents.TaskIntents
import org.tasks.jobs.WorkManager
import org.tasks.markdown.MarkdownProvider
import org.tasks.preferences.PermissionChecker
import org.tasks.preferences.Preferences
import org.tasks.receivers.CompleteTaskReceiver
import org.tasks.reminders.NotificationActivity
import org.tasks.reminders.SnoozeActivity
import org.jetbrains.compose.resources.StringResource
import org.tasks.reminders.SnoozeOption
import org.tasks.reminders.snoozeOptions
import org.tasks.resources.getString
import org.tasks.themes.ColorProvider
import org.tasks.time.DateTime
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.rmd_NoA_done
import tasks.kmp.generated.resources.rmd_NoA_snooze
import timber.log.Timber
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import tasks.kmp.generated.resources.task_count
import org.tasks.resources.getPluralString

@Singleton
class NotificationManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val preferences: Preferences,
    private val notificationDao: NotificationDao,
    private val taskDao: TaskDao,
    private val locationDao: LocationDao,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val notificationManager: ThrottledNotificationManager,
    private val markdownProvider: MarkdownProvider,
    private val permissionChecker: PermissionChecker,
    private val workManager: WorkManager,
) : Notifier {
    @InterruptionFilter
    val currentInterruptionFilter: Int
        get() = notificationManager.currentInterruptionFilter

    private val colorProvider = ColorProvider(context)

    @Volatile
    private var cachedLocaleContext: Pair<Locale, Context>? = null

    private val localeContext: Context
        get() {
            if (atLeastTiramisu()) {
                return context
            }
            val locale = Locale.getDefault()
            val configuration = context.resources.configuration
            if (ConfigurationCompat.getLocales(configuration)[0] == locale) {
                return context
            }
            cachedLocaleContext?.takeIf { it.first == locale }?.let { return it.second }
            return context
                .createConfigurationContext(
                    Configuration(configuration).apply { setLocale(locale) }
                )
                .also { cachedLocaleContext = locale to it }
        }
    private val queue = NotificationLimiter(MAX_NOTIFICATIONS)

    @SuppressLint("CheckResult")
    override suspend fun cancel(id: Long, reason: CancelReason) {
        if (id == SUMMARY_NOTIFICATION_ID.toLong()) {
            cancel(notificationDao.getAll() + id, reason)
        } else {
            cancel(listOf(id), reason)
        }
    }

    @SuppressLint("CheckResult")
    override suspend fun cancel(ids: List<Long>, reason: CancelReason) {
        Timber.d("Cancelling notifications for $ids reason=$reason")
        coroutineScope {
            launch {
                for (id in ids) {
                    notificationManager.cancel(id.toInt())
                }
            }
        }
        queue.remove(ids)
        notificationDao.deleteAll(ids)
        coroutineScope {
            launch {
                notifyTasks(emptyList(), alert = false, nonstop = false, fiveTimes = false)
            }
        }
    }

    @SuppressLint("CheckResult")
    override suspend fun cancelAll(reason: CancelReason) =
        cancel(SUMMARY_NOTIFICATION_ID.toLong(), reason)

    @SuppressLint("MissingPermission")
    override suspend fun refreshNotification(taskId: Long) {
        val reminder = notificationDao.get(taskId) ?: return
        if (!permissionChecker.canNotify()) return
        val builder = getTaskNotification(reminder) ?: return
        builder.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
        notificationManager.update(taskId.toInt(), builder)
        if (preferences.bundleNotifications()) {
            val summary = buildSummary(notify = false, newNotifications = emptyList()) ?: return
            notificationManager.update(SUMMARY_NOTIFICATION_ID, summary)
        }
    }

    override fun triggerNotifications() {
        workManager.triggerNotifications()
    }

    @SuppressLint("MissingPermission")
    suspend fun restoreNotifications(cancelExisting: Boolean) {
        if (!permissionChecker.canNotify()) {
            Timber.w("Notifications disabled")
            return
        }
        val notifications = notificationDao.getAllOrdered()
        if (cancelExisting) {
            for (notification in notifications) {
                notificationManager.cancel(notification.taskId.toInt())
            }
        }
        if (preferences.bundleNotifications() && notifications.size > 1) {
            updateSummary(
                    notify = false,
                    nonStop = false,
                    fiveTimes = false,
                    newNotifications = emptyList(),
                )
            val posted = createNotifications(
                    notifications = notifications,
                    alert = false,
                    nonstop = false,
                    fiveTimes = false,
            )
            if (posted.size != notifications.size) {
                updateSummary(
                        notify = false,
                        nonStop = false,
                        fiveTimes = false,
                        newNotifications = emptyList(),
                    )
            }
        } else {
            createNotifications(
                    notifications = notifications,
                    alert = false,
                    nonstop = false,
                    fiveTimes = false,
                    useGroupKey = false,
                )
            cancelSummaryNotification()
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun notifyTasks(
        newNotifications: List<Notification>,
        alert: Boolean,
        nonstop: Boolean,
        fiveTimes: Boolean
    ): Collection<Long> {
        if (!permissionChecker.canNotify()) {
            Timber.w("Notifications disabled, holding ${newNotifications.size}")
            return emptyList()
        }
        val existingNotifications = notificationDao.getAllOrdered()
        notificationDao.insertAll(newNotifications)
        val totalCount = existingNotifications.size + newNotifications.size
        var summariseAfterCleanup = false
        val posted = when {
            totalCount == 0 -> {
                cancelSummaryNotification()
                emptyList()
            }
            preferences.bundleNotifications() -> {
                updateSummary(
                        notify = false,
                        nonStop = false,
                        fiveTimes = false,
                        newNotifications = emptyList(),
                )
                if (existingNotifications.size == 1) {
                    createNotifications(
                            notifications = existingNotifications,
                            alert = false,
                            nonstop = false,
                            fiveTimes = false,
                    )
                }
                when {
                    newNotifications.size == 1 -> createNotifications(
                        notifications = newNotifications,
                        alert = alert,
                        nonstop = nonstop,
                        fiveTimes = fiveTimes,
                    )
                    newNotifications.size > 1 -> createNotifications(
                            notifications = newNotifications,
                            alert = false,
                            nonstop = false,
                            fiveTimes = false,
                        ).also { summariseAfterCleanup = true }
                    else -> emptyList()
                }
            }
            else -> createNotifications(
                notifications = newNotifications,
                alert = alert,
                nonstop = nonstop,
                fiveTimes = fiveTimes,
                useGroupKey = false,
            )
        }
        val discarded = undeliveredRows(
            attempted = newNotifications.map { it.taskId },
            delivered = posted,
            existing = existingNotifications.mapTo(mutableSetOf()) { it.taskId },
        )
        if (discarded.isNotEmpty()) {
            Timber.w("Undelivered, dropping rows: $discarded")
            notificationDao.deleteAll(discarded)
        }
        if (summariseAfterCleanup && posted.isNotEmpty()) {
            updateSummary(alert, nonstop, fiveTimes, newNotifications)
        } else if (discarded.isNotEmpty() && preferences.bundleNotifications()) {
            updateSummary(
                notify = false,
                nonStop = false,
                fiveTimes = false,
                newNotifications = emptyList(),
            )
        }
        refreshBroadcaster.broadcastRefresh()
        return posted
    }

    @SuppressLint("MissingPermission")
    private suspend fun createNotifications(
        notifications: List<Notification>,
        alert: Boolean,
        nonstop: Boolean,
        fiveTimes: Boolean,
        useGroupKey: Boolean = true,
    ): List<Long> {
        if (permissionChecker.canNotify()) {
            preferences.warnNotificationsDisabled = true
        } else {
            Timber.w("Notifications disabled")
            return emptyList()
        }
        if (notifications.isEmpty()) {
            Timber.d("No notifications to post")
            return emptyList()
        }
        Timber.d("Posting notifications alert=$alert nonstop=$nonstop fiveTimes=$fiveTimes useGroupKey=$useGroupKey\n${notifications.joinToString("\n")}")
        var alert = alert
        val posted = mutableListOf<Long>()
        for (notification in notifications) {
            when (val result = buildTaskNotification(notification)) {
                TaskNotification.Stale -> {
                    Timber.d("Cancelling notification for ${notification.taskId} reason=${CancelReason.STALE}")
                    notificationManager.cancel(notification.taskId.toInt())
                    notificationDao.delete(notification.taskId)
                }
                is TaskNotification.Ready -> {
                    val builder = result.builder
                    builder
                            .setGroup(if (useGroupKey) GROUP_KEY else notification.taskId.toString())
                            .setGroupAlertBehavior(
                                    if (alert) NotificationCompat.GROUP_ALERT_CHILDREN else NotificationCompat.GROUP_ALERT_SUMMARY)
                    val notifyResult = notify(
                        notification.taskId,
                        builder,
                        alert,
                        nonstop,
                        fiveTimes,
                        notification.type,
                    )
                    if (notifyResult.posted) {
                        val reminderTime = DateTime(notification.timestamp).endOfMinute().millis
                        taskDao.setLastNotified(notification.taskId, reminderTime)
                        posted.add(notification.taskId)
                    }
                    if (notifyResult.evicted.isNotEmpty()) {
                        posted.removeAll(notifyResult.evicted.toSet())
                    }
                    alert = false
                }
            }
        }
        return posted
    }

    data class NotifyResult(val posted: Boolean, val evicted: List<Long> = emptyList())

    @SuppressLint("MissingPermission")
    suspend fun notify(
            notificationId: Long,
            builder: NotificationCompat.Builder,
            alert: Boolean,
            nonstop: Boolean,
            fiveTimes: Boolean,
            type: Int? = null,
    ): NotifyResult {
        if (!permissionChecker.canNotify()) {
            return NotifyResult(posted = false)
        }
        if (preUpsideDownCake()) {
            builder.setLocalOnly(!preferences.getBoolean(R.string.p_wearable_notifications, true))
        }
        val notification = builder.build()
        var ringTimes = if (fiveTimes) 5 else 1
        if (alert && nonstop) {
            notification.flags = notification.flags or NotificationCompat.FLAG_INSISTENT
            ringTimes = 1
        }
        if (preferences.usePersistentReminders()) {
            notification.flags = notification.flags or
                    NotificationCompat.FLAG_NO_CLEAR or
                    NotificationCompat.FLAG_ONGOING_EVENT
        }
        val deleteIntent = Intent(context, NotificationClearedReceiver::class.java)
        deleteIntent.putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        type?.let { deleteIntent.putExtra(EXTRA_NOTIFICATION_TYPE, it) }
        notification.deleteIntent = PendingIntent.getBroadcast(
            context,
            notificationId.toInt(),
            deleteIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val evicted = queue.add(notificationId)
        if (evicted.size > 0) {
            cancel(evicted, CancelReason.EVICTED)
        }
        for (i in 0 until ringTimes) {
            if (i > 0) {
                notificationManager.pause(2000)
            }
            notificationManager.notify(notificationId.toInt(), notification)
        }
        return NotifyResult(posted = true, evicted = evicted)
    }

    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    private suspend fun updateSummary(
            notify: Boolean,
            nonStop: Boolean,
            fiveTimes: Boolean,
            newNotifications: List<Notification>,
    ) {
        val builder = buildSummary(notify, newNotifications)
        if (builder == null) {
            cancelSummaryNotification()
            return
        }
        notify(SUMMARY_NOTIFICATION_ID.toLong(), builder, notify, nonStop, fiveTimes)
    }

    private suspend fun buildSummary(
        notify: Boolean,
        newNotifications: List<Notification>,
    ): NotificationCompat.Builder? {
        val tasks = taskDao.activeNotifications()
        val taskCount = tasks.size
        if (taskCount == 0) return null
        Timber.d("Updating summary taskCount=$taskCount notify=$notify newNotifications=$newNotifications")
        val taskIds = tasks.map { it.id }
        var maxPriority = 3
        val localized = localeContext
        val summaryTitle = getPluralString(Res.plurals.task_count, taskCount, taskCount)
        val style = NotificationCompat.InboxStyle().setBigContentTitle(summaryTitle)
        val titles: MutableList<String?> = ArrayList()
        val ticker: MutableList<String?> = ArrayList()
        for (task in tasks) {
            val title = task.title
            style.addLine(title)
            titles.add(title)
            maxPriority = min(maxPriority, task.priority)
        }
        for (notification in newNotifications) {
            tasks.find { it.id == notification.taskId }?.let { ticker.add(it.title) }
        }
        val builder = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_DEFAULT)
                .setContentTitle(summaryTitle)
                .setContentText(
                        titles.joinToString(localized.getString(R.string.list_separator_with_space)))
                .setShowWhen(true)
                .setSmallIcon(R.drawable.ic_done_all_white_24dp)
                .setStyle(style)
                .setColor(colorProvider.getPriorityColor(maxPriority))
                .setOnlyAlertOnce(false)
                .setContentIntent(
                        PendingIntent.getActivity(
                                context,
                                0,
                                TaskIntents.getTaskListIntent(context, NotificationsFilter.create()),
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                        )
                )
                .setGroupSummary(true)
                .setGroup(GROUP_KEY)
                .setTicker(
                        ticker.joinToString(localized.getString(R.string.list_separator_with_space)))
                .setGroupAlertBehavior(
                        if (notify) NotificationCompat.GROUP_ALERT_SUMMARY else NotificationCompat.GROUP_ALERT_CHILDREN)
        notificationDao.latestTimestamp()?.let { builder.setWhen(it) }
        val snoozeIntent = SnoozeActivity.newIntent(context, taskIds)
        builder.addAction(
                R.drawable.ic_snooze_white_24dp,
                localized.getString(R.string.snooze_all),
                PendingIntent.getActivity(
                    context,
                    0,
                    snoozeIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
        )
        return builder
    }

    data class ActionLabels(
        val complete: String,
        val snooze: String,
        val snoozeOptions: List<String>,
    )

    private suspend fun actionLabels(options: List<SnoozeOption>): ActionLabels {
        val wanted = buildList {
            add(Res.string.rmd_NoA_done)
            add(Res.string.rmd_NoA_snooze)
            options.forEach { add(it.label) }
        }
        val locale = Locale.getDefault()
        cachedActionLabels?.let { (key, labels) -> if (key == locale to wanted) return labels }
        val resolved = wanted.map { getString(it) }
        return ActionLabels(
            complete = resolved[0],
            snooze = resolved[1],
            snoozeOptions = resolved.drop(2),
        ).also { cachedActionLabels = (locale to wanted) to it }
    }

    @Volatile
    private var cachedActionLabels:
            Pair<Pair<Locale, List<StringResource>>, ActionLabels>? = null

    sealed interface TaskNotification {
        data class Ready(val builder: NotificationCompat.Builder) : TaskNotification

        data object Stale : TaskNotification
    }

    suspend fun getTaskNotification(notification: Notification): NotificationCompat.Builder? =
        (buildTaskNotification(notification) as? TaskNotification.Ready)?.builder

    suspend fun buildTaskNotification(notification: Notification): TaskNotification {
        val id = notification.taskId
        val type = notification.type
        val `when` = notification.timestamp
        val task = taskDao.fetch(id)
        if (task == null) {
            Timber.e("Could not find %s", id)
            return TaskNotification.Stale
        }

        // you're done, or not yours - don't sound, do delete
        if (task.isCompleted || task.isDeleted) {
            return TaskNotification.Stale
        }

        val snoozeOptions = snoozeOptions(preferences.quickPickTimes)
        val (completeLabel, snoozeActionLabel, snoozeLabels) = actionLabels(snoozeOptions)

        // read properties
        val localized = localeContext
        val markdown = markdownProvider.markdown(force = true)
        val taskTitle = markdown.toMarkdown(task.title)?.toString()
        val taskDescription = markdown.toMarkdown(task.notes)?.toString()

        val builder = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentTitle(taskTitle)
                .setColor(colorProvider.getPriorityColor(task.priority))
                .setSmallIcon(R.drawable.ic_check_white_24dp)
                .setWhen(`when`)
                .setOnlyAlertOnce(false)
                .setShowWhen(true)
                .setTicker(taskTitle)
        val intent = NotificationActivity.newIntent(context, taskTitle.toString(), id, task.readOnly)
        builder.setContentIntent(
                PendingIntent.getActivity(
                    context,
                    id.toInt(),
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
        )
        when {
            type == Alarm.TYPE_GEO_ENTER || type == Alarm.TYPE_GEO_EXIT -> {
                val place = locationDao.getPlace(notification.location!!)
                if (place != null) {
                    builder.setContentText(
                        localized.getString(
                            if (type == Alarm.TYPE_GEO_ENTER) R.string.location_arrived else R.string.location_departed,
                            place.displayName
                        )
                    )
                }
            }
            taskDescription?.isNotBlank() == true -> {
                builder
                    .setContentText(taskDescription)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(taskDescription))
            }
        }
        val completeIntent = Intent(context, CompleteTaskReceiver::class.java)
        completeIntent.putExtra(CompleteTaskReceiver.TASK_ID, id)
        val completePendingIntent = PendingIntent.getBroadcast(
            context,
            id.toInt(),
            completeIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val completeAction = NotificationCompat.Action.Builder(
                R.drawable.ic_check_white_24dp,
                completeLabel,
                completePendingIntent)
                .build()
        val snoozeIntent = SnoozeActivity.newIntent(context, id)
        val snoozePendingIntent = PendingIntent.getActivity(
            context,
            id.toInt(),
            snoozeIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val wearableExtender = NotificationCompat.WearableExtender()
        if (!task.readOnly) {
            wearableExtender.addAction(completeAction)
        }
        for ((snoozeOption, snoozeLabel) in snoozeOptions.zip(snoozeLabels)) {
            val timestamp = snoozeOption.timestamp
            val wearableIntent = SnoozeActivity.newIntent(context, id)
            wearableIntent.action = "snooze-$id-${snoozeOption.label.key}"
            wearableIntent.putExtra(SnoozeActivity.EXTRA_SNOOZE_TIME, timestamp)
            val wearablePendingIntent = PendingIntent.getActivity(
                context,
                id.toInt(),
                wearableIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            wearableExtender.addAction(
                    NotificationCompat.Action.Builder(
                            R.drawable.ic_snooze_white_24dp,
                            snoozeLabel,
                            wearablePendingIntent)
                            .build())
        }
        if (!task.readOnly) {
            builder.addAction(completeAction)
        }
        return TaskNotification.Ready(
                builder
                        .addAction(
                                R.drawable.ic_snooze_white_24dp,
                                snoozeActionLabel,
                                snoozePendingIntent)
                        .extend(wearableExtender)
        )
    }

    @SuppressLint("MissingPermission")
    override suspend fun updateTimerNotification() {
        if (!permissionChecker.hasNotificationPermission()) {
            return
        }
        val count = taskDao.activeTimers()
        if (count == 0) {
            cancel(Constants.NOTIFICATION_TIMER.toLong(), CancelReason.TIMER)
        } else {
            val filter = TimerFilter.create()
            val notifyIntent = TaskIntents.getTaskListIntent(context, filter)
            val pendingIntent = PendingIntent.getActivity(
                context,
                Constants.NOTIFICATION_TIMER,
                notifyIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val r = localeContext.resources
            val appName = r.getString(R.string.app_name)
            val text = r.getString(
                R.string.TPl_notification, r.getQuantityString(R.plurals.Ntasks, count, count)
            )
            val builder =
                NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_TIMERS)
                    .setContentIntent(pendingIntent)
                    .setContentTitle(appName)
                    .setContentText(text)
                    .setWhen(currentTimeMillis())
                    .setSmallIcon(R.drawable.ic_timer_white_24dp)
                    .setAutoCancel(false)
                    .setOngoing(true)
            notify(
                Constants.NOTIFICATION_TIMER.toLong(),
                builder,
                alert = false,
                nonstop = false,
                fiveTimes = false
            )
        }
    }

    private fun cancelSummaryNotification() {
        Timber.d("Cancelling summary notification")
        notificationManager.cancel(SUMMARY_NOTIFICATION_ID)
    }

    companion object {
        const val NOTIFICATION_CHANNEL_DEFAULT = "notifications"
        const val NOTIFICATION_CHANNEL_TASKER = "notifications_tasker"
        const val NOTIFICATION_CHANNEL_TIMERS = "notifications_timers"
        const val NOTIFICATION_CHANNEL_MISCELLANEOUS = "notifications_miscellaneous"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_NOTIFICATION_TYPE = "extra_notification_type"
        const val SUMMARY_NOTIFICATION_ID = 0
        private const val GROUP_KEY = "tasks"

        fun Context.createMiscellaneousNotificationChannel() {
            if (!preS()) {
                return
            }
            createNotificationChannel(
                NOTIFICATION_CHANNEL_MISCELLANEOUS,
                R.string.miscellaneous,
                false,
            )
        }

        fun Context.createNotificationChannel(channelId: String, nameResId: Int, alert: Boolean) {
            getSystemService(android.app.NotificationManager::class.java)
                .createNotificationChannel(channelId, getString(nameResId), alert)
        }

        fun android.app.NotificationManager.createNotificationChannel(
            channelId: String, channelName: String, alert: Boolean
        ) {
            val importance = if (alert) android.app.NotificationManager.IMPORTANCE_HIGH else android.app.NotificationManager.IMPORTANCE_LOW
            val notificationChannel = NotificationChannel(channelId, channelName, importance)
            notificationChannel.enableLights(alert)
            notificationChannel.enableVibration(alert)
            notificationChannel.setShowBadge(alert)
            createNotificationChannel(notificationChannel)
        }
    }
}
