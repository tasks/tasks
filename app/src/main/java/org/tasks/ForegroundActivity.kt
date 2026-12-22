package org.tasks

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.todoroo.astrid.activity.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
import java.lang.ref.WeakReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ForegroundActivity(
    private val hostsSignIn: (Activity) -> Boolean,
) : Application.ActivityLifecycleCallbacks {
    @Inject constructor() : this({ it is MainActivity })

    private val resumed = MutableStateFlow<List<WeakReference<Activity>>>(emptyList())

    suspend fun awaitResumed(): Activity =
        resumed
            .mapNotNull { activities ->
                activities.asReversed().firstNotNullOfOrNull { ref ->
                    ref.get()?.takeIf { !it.isFinishing }
                }
            }
            .first()

    override fun onActivityResumed(activity: Activity) {
        if (hostsSignIn(activity)) {
            resumed.update { it.without(activity) + WeakReference(activity) }
        }
    }

    override fun onActivityPaused(activity: Activity) {
        resumed.update { it.without(activity) }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}

    private fun List<WeakReference<Activity>>.without(activity: Activity) =
        filter { it.get().let { tracked -> tracked != null && tracked !== activity } }
}
