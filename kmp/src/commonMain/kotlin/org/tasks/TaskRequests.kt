package org.tasks

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import org.tasks.data.UUIDHelper
import org.tasks.data.entity.Place
import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskAttachment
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
    ) {
        override fun toString() =
            "Launch(filter=$filter, task=$task, addAccount=$addAccount, openSettings=$openSettings)"
    }

    private val pendingLaunch = MutableStateFlow<Launch?>(null)
    val launchRequests: Flow<Launch> = pendingLaunch.filterNotNull()

    private val drafts = MutableStateFlow<Map<String, Task>>(emptyMap())

    fun launch(
        filter: Filter? = null,
        task: Task? = null,
        addAccount: Boolean = false,
        openSettings: Boolean = false,
    ): Launch? {
        if (filter == null && task == null && !addAccount && !openSettings) {
            return null
        }
        pendingLaunch.value?.let { replaced ->
            Logger.i(TAG) { "Replacing $replaced" }
            replaced.task?.let { takeDraft(it.remoteId) }
        }
        val destination = task?.let { destination(it) }
        return Launch(filter, destination, addAccount, openSettings).also {
            Logger.i(TAG) { "Posting $it" }
            pendingLaunch.value = it
        }
    }

    fun consume(launch: Launch): Boolean = pendingLaunch.compareAndSet(launch, null)

    suspend fun awaitTaken(launch: Launch) {
        pendingLaunch.first { it !== launch }
    }

    fun cancelLaunch(launch: Launch) {
        if (pendingLaunch.compareAndSet(launch, null)) {
            Logger.i(TAG) { "Cancelled $launch" }
            launch.task?.let { takeDraft(it.remoteId) }
        }
    }

    fun destination(task: Task): TaskEditDestination =
        if (task.isNew) {
            val draft = if (Task.isUuidEmpty(task.remoteId)) {
                task.copy(remoteId = UUIDHelper.newUUID())
            } else {
                task
            }
            drafts.update { current -> current + (draft.uuid to draft) }
            TaskEditDestination(
                taskId = 0L,
                remoteId = draft.uuid,
                draftHasPlaceOrAttachments = draft.hasTransitory(Place.KEY) ||
                    draft.getTransitory<List<*>>(TaskAttachment.KEY)?.isNotEmpty() == true,
            )
        } else {
            TaskEditDestination(taskId = task.id, remoteId = task.uuid)
        }

    fun destination(task: Task, filter: Filter?, title: String?): TaskEditDestination {
        val destination = destination(task)
        return if (destination.taskId == 0L) {
            val target = newTaskDestination(filter, title)
            destination.copy(listId = target.listId, tagUuid = target.tagUuid, title = title)
        } else {
            destination
        }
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
        private const val TAG = "TaskRequests"
    }
}
