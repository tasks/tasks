package org.tasks.caldav.push

import android.content.Context
import android.net.ConnectivityManager
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import org.tasks.analytics.Firebase
import org.tasks.injection.BaseWorker

@HiltWorker
class SubscriptionWork @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    firebase: Firebase,
    private val manager: DavPushManager,
) : BaseWorker(context, params, firebase) {
    override suspend fun run(): Result {
        val instance = inputData.getString(DavPushManager.EXTRA_INSTANCE) ?: return Result.success()
        val network = ContextCompat.getSystemService(context, ConnectivityManager::class.java)
        if (network?.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) {
            return Result.retry()
        }
        return if (manager.maintain(instance)) Result.success() else Result.retry()
    }
}
