package com.todoroo.astrid.activity

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import androidx.core.content.IntentCompat.getParcelableExtra
import com.todoroo.astrid.activity.MainActivity.Companion.CREATE_SOURCE
import com.todoroo.astrid.activity.MainActivity.Companion.CREATE_TASK
import com.todoroo.astrid.activity.MainActivity.Companion.FINISH_AFFINITY
import com.todoroo.astrid.activity.MainActivity.Companion.LOAD_FILTER
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_ADD_ACCOUNT
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_FILTER
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_SETTINGS
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_TASK
import com.todoroo.astrid.activity.MainActivity.Companion.REMOVE_TASK
import com.todoroo.astrid.service.TaskCreator
import kotlinx.parcelize.Parcelize
import org.tasks.analytics.Firebase
import org.tasks.data.entity.Task
import org.tasks.extensions.broughtToFront
import org.tasks.extensions.isFromHistory
import org.tasks.filters.Filter
import org.tasks.preferences.DefaultFilterProvider
import timber.log.Timber
import javax.inject.Inject

class MainIntents @Inject constructor(
    private val defaultFilterProvider: DefaultFilterProvider,
    private val taskCreator: TaskCreator,
    private val firebase: Firebase,
) {
    fun request(intent: Intent): LaunchRequest? {
        if (intent.isFromHistory) {
            return null
        }
        val createTask = intent.hasExtra(CREATE_TASK)
        val request = LaunchRequest(
            filter = getParcelableExtra(intent, OPEN_FILTER, Filter::class.java),
            filterPreference = intent.getStringExtra(LOAD_FILTER),
            task = if (createTask) null else getParcelableExtra(intent, OPEN_TASK, Task::class.java),
            createTask = createTask,
            createSource = intent.getStringExtra(CREATE_SOURCE),
            addAccount = intent.getBooleanExtra(OPEN_ADD_ACCOUNT, false),
            openSettings = intent.getBooleanExtra(OPEN_SETTINGS, false),
        )
        listOf(OPEN_FILTER, LOAD_FILTER, CREATE_TASK, CREATE_SOURCE, OPEN_ADD_ACCOUNT, OPEN_SETTINGS)
            .forEach(intent::removeExtra)
        if (!createTask) {
            intent.removeExtra(OPEN_TASK)
        }
        return request.takeIf { it != LaunchRequest() }
    }

    suspend fun filter(request: LaunchRequest, onFilterNotFound: () -> Unit = {}): Filter? =
        request.filter
            ?: request.filterPreference?.let {
                defaultFilterProvider.getFilterOrNull(it)
                    ?: run {
                        onFilterNotFound()
                        null
                    }
            }

    suspend fun task(request: LaunchRequest, filter: Filter?): Task? =
        if (request.createTask) {
            firebase.addTask(request.createSource ?: "unknown")
            taskCreator.createWithValues(filter ?: defaultFilterProvider.getDefaultList(), "")
        } else {
            request.task
        }
}

@Parcelize
data class LaunchRequest(
    val filter: Filter? = null,
    val filterPreference: String? = null,
    val task: Task? = null,
    val createTask: Boolean = false,
    val createSource: String? = null,
    val addAccount: Boolean = false,
    val openSettings: Boolean = false,
) : Parcelable {
    val opensTask: Boolean get() = createTask || task != null
}

fun Activity.finishIfOpenedForTask() {
    when {
        intent.finishAffinity -> {
            Timber.d("finishAffinity")
            finishAffinity()
        }
        intent.removeTask -> {
            Timber.d("removeTask")
            moveTaskToBack(true)
            finish()
        }
    }
}

private const val EXTRA_CALLER_TOKEN = "caller_token"
private const val ACTION_CALLER_TOKEN = "org.tasks.CALLER_TOKEN"

fun MainActivity.Companion.intent(context: Context): Intent =
    Intent(context, MainActivity::class.java).markInternal(context)

private fun Intent.markInternal(context: Context): Intent =
    putExtra(EXTRA_CALLER_TOKEN, callerToken(context))

fun Intent.removeUntrustedExtras(context: Context) {
    val token = runCatching {
        getParcelableExtra(this, EXTRA_CALLER_TOKEN, PendingIntent::class.java)
    }.getOrNull()
    if (token != null && token == callerToken(context)) {
        return
    }
    if (extras == null) {
        return
    }
    val loadFilter = runCatching { getStringExtra(LOAD_FILTER) }.getOrNull()
    val createTask = runCatching { hasExtra(CREATE_TASK) }.getOrDefault(false)
    replaceExtras(Bundle().apply {
        loadFilter?.let { putString(LOAD_FILTER, it) }
        if (createTask) putLong(CREATE_TASK, 0L)
    })
}

private fun callerToken(context: Context): PendingIntent =
    PendingIntent.getBroadcast(
        context,
        0,
        Intent(ACTION_CALLER_TOKEN).setPackage(context.packageName),
        PendingIntent.FLAG_IMMUTABLE,
    )

private val Intent.removeTask: Boolean
    get() = try {
        getBooleanExtra(REMOVE_TASK, false) && !isFromHistory && !broughtToFront
    } finally {
        removeExtra(REMOVE_TASK)
    }

private val Intent.finishAffinity: Boolean
    get() = try {
        getBooleanExtra(FINISH_AFFINITY, false) && !isFromHistory && !broughtToFront
    } finally {
        removeExtra(FINISH_AFFINITY)
    }
