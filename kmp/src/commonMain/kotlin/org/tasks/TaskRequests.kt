package org.tasks

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import org.tasks.data.UUIDHelper
import org.tasks.data.entity.Task
import org.tasks.filters.Filter

class TaskRequests {
    class OpenRequest internal constructor(
        val destination: TaskEditDestination,
        private val opened: CompletableDeferred<Boolean>,
    ) {
        fun complete(accepted: Boolean) {
            opened.complete(accepted)
        }
    }

    private val _openRequests = MutableSharedFlow<OpenRequest>(extraBufferCapacity = 1)
    val openRequests: SharedFlow<OpenRequest> = _openRequests

    private val accepting = MutableStateFlow(true)

    fun acceptOpenRequests(enabled: Boolean) {
        accepting.value = enabled
    }

    private val _snoozeRequests = Channel<Long>(Channel.BUFFERED)
    val snoozeRequests: Flow<Long> = _snoozeRequests.receiveAsFlow()

    suspend fun open(destination: TaskEditDestination): Boolean {
        if (!accepting.value) {
            return false
        }

        if (_openRequests.subscriptionCount.value == 0) {
            return false
        }
        val opened = CompletableDeferred<Boolean>()
        if (!_openRequests.tryEmit(OpenRequest(destination, opened))) {
            return false
        }
        return withTimeoutOrNull(OPEN_TIMEOUT_MS) { opened.await() } ?: false
    }

    fun snooze(taskId: Long) {
        _snoozeRequests.trySend(taskId)
    }

    class Launch internal constructor(
        val filter: Filter?,
        val task: TaskEditDestination?,
        val addAccount: Boolean,
        val openSettings: Boolean,
    )

    private val pendingLaunch = MutableStateFlow<Launch?>(null)
    val launchRequests: Flow<Launch> = pendingLaunch.filterNotNull()

    private val drafts = MutableStateFlow<Map<String, Task>>(emptyMap())

    fun launch(
        filter: Filter? = null,
        task: Task? = null,
        addAccount: Boolean = false,
        openSettings: Boolean = false,
    ) {
        if (filter == null && task == null && !addAccount && !openSettings) {
            return
        }
        pendingLaunch.value?.task?.let { takeDraft(it.remoteId) }
        val destination = task?.let { destination(it) }
        pendingLaunch.value = Launch(filter, destination, addAccount, openSettings)
    }

    fun consume(launch: Launch): Boolean = pendingLaunch.compareAndSet(launch, null)

    fun destination(task: Task): TaskEditDestination =
        if (task.isNew) {
            val draft = if (Task.isUuidEmpty(task.remoteId)) {
                task.copy(remoteId = UUIDHelper.newUUID())
            } else {
                task
            }
            drafts.update { current -> current + (draft.uuid to draft) }
            TaskEditDestination(taskId = 0L, remoteId = draft.uuid)
        } else {
            TaskEditDestination(taskId = task.id, remoteId = task.uuid)
        }

    fun takeDraft(remoteId: String): Task? {
        var taken: Task? = null
        drafts.update { current ->
            taken = current[remoteId]
            current - remoteId
        }
        return taken
    }

    companion object {
        private const val OPEN_TIMEOUT_MS = 5_000L
    }
}
