package com.todoroo.astrid.service

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tasks.caldav.push.DavPushManager
import org.tasks.caldav.push.optionalPush
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.dao.DeletionDao
import org.tasks.data.dao.LocationDao
import org.tasks.data.dao.UserActivityDao
import org.tasks.data.pictureUri
import org.tasks.files.FileHelper
import org.tasks.location.LocationService
import org.tasks.notifications.CancelReason
import org.tasks.notifications.NotificationManager
import org.tasks.service.TaskCleanup
import javax.inject.Inject

class AndroidCleanup @Inject constructor(
    @ApplicationContext private val context: Context,
    private val push: dagger.Lazy<DavPushManager>,
    private val deletionDao: DeletionDao,
    private val notificationManager: NotificationManager,
    private val locationService: LocationService,
    private val userActivityDao: UserActivityDao,
    private val locationDao: LocationDao,
) : TaskCleanup {

    override suspend fun disconnect(account: CaldavAccount) {
        if (account.isCaldavAccount && !account.isTasksOrg) {
            withContext(Dispatchers.IO) {
                optionalPush { push.get().disable(account, deleting = true) }
            }
        }
    }

    override suspend fun cleanup(tasks: List<Long>) {
        if (tasks.isEmpty()) {
            return
        }
        notificationManager.cancel(tasks, CancelReason.CLEANUP)
        tasks.forEach { task ->
            locationDao.getGeofencesForTask(task).forEach {
                locationDao.delete(it)
                locationService.updateGeofences(it.place!!)
            }
            userActivityDao.getComments(task).forEach {
                FileHelper.delete(context, it.pictureUri)
                userActivityDao.delete(it)
            }
        }
        coroutineScope {
            launch(Dispatchers.IO) {
                notificationManager.updateTimerNotification()
                deletionDao.purgeDeleted()
            }
        }
    }
}
