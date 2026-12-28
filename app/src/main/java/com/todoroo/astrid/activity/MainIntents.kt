package com.todoroo.astrid.activity

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.content.IntentCompat.getParcelableExtra
import com.todoroo.astrid.activity.MainActivity.Companion.CREATE_SOURCE
import com.todoroo.astrid.activity.MainActivity.Companion.CREATE_TASK
import com.todoroo.astrid.activity.MainActivity.Companion.FINISH_AFFINITY
import com.todoroo.astrid.activity.MainActivity.Companion.LOAD_FILTER
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_ADD_ACCOUNT
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_FILTER
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_TASK
import com.todoroo.astrid.activity.MainActivity.Companion.REMOVE_TASK
import com.todoroo.astrid.service.TaskCreator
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
    suspend fun filter(intent: Intent, onFilterNotFound: () -> Unit): Filter? =
        intent.getFilter
            ?: intent.getFilterString?.let {
                defaultFilterProvider.getFilterOrNull(it)
                    ?: run {
                        onFilterNotFound()
                        null
                    }
            }

    suspend fun task(intent: Intent, filter: Filter?): Task? = when {
        intent.isFromHistory -> null
        intent.hasExtra(CREATE_TASK) -> {
            val source = intent.getStringExtra(CREATE_SOURCE)
            firebase.addTask(source ?: "unknown")
            intent.removeExtra(CREATE_TASK)
            intent.removeExtra(CREATE_SOURCE)
            taskCreator.createWithValues(filter ?: defaultFilterProvider.getDefaultList(), "")
        }

        intent.hasExtra(OPEN_TASK) -> {
            val task = getParcelableExtra(intent, OPEN_TASK, Task::class.java)
            intent.removeExtra(OPEN_TASK)
            task
        }

        else -> null
    }

    fun addAccount(intent: Intent): Boolean = intent.consume(OPEN_ADD_ACCOUNT)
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

fun Intent.markInternal(context: Context): Intent =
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

internal fun Intent.consume(extra: String): Boolean =
    getBooleanExtra(extra, false).also {
        if (it) {
            removeExtra(extra)
        }
    }

private val Intent.getFilter: Filter?
    get() = if (isFromHistory) {
        null
    } else {
        getParcelableExtra(this, OPEN_FILTER, Filter::class.java)?.also {
            removeExtra(OPEN_FILTER)
        }
    }

private val Intent.getFilterString: String?
    get() = if (isFromHistory) {
        null
    } else {
        getStringExtra(LOAD_FILTER)?.also {
            removeExtra(LOAD_FILTER)
        }
    }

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
