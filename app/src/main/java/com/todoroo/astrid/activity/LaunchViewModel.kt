package com.todoroo.astrid.activity

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.koin.java.KoinJavaComponent
import org.tasks.TaskRequests
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class LaunchViewModel internal constructor(
    private val savedStateHandle: SavedStateHandle,
    private val mainIntents: MainIntents,
    private val taskRequests: TaskRequests,
) : ViewModel() {
    @Inject constructor(
        savedStateHandle: SavedStateHandle,
        mainIntents: MainIntents,
    ) : this(savedStateHandle, mainIntents, KoinJavaComponent.get(TaskRequests::class.java))

    private var started = false
    private var job: Job? = null
    private var posted: TaskRequests.Launch? = null
    private val _filterNotFound = Channel<Unit>(Channel.CONFLATED)
    val filterNotFound = _filterNotFound.receiveAsFlow()

    fun request(request: LaunchRequest) {
        Timber.i("Requested $request")
        savedStateHandle[PENDING_LAUNCH] = request
        if (started) {
            resolve(request)
        }
    }

    fun start() {
        if (started) {
            return
        }
        started = true
        savedStateHandle.get<LaunchRequest>(PENDING_LAUNCH)?.let {
            Timber.i("Starting $it")
            resolve(it)
        }
    }

    private fun resolve(request: LaunchRequest) {
        job?.cancel()
        posted?.let { taskRequests.cancelLaunch(it) }
        posted = null
        job = viewModelScope.launch {
            val filter = mainIntents.filter(request) { _filterNotFound.trySend(Unit) }
            val task = mainIntents.task(request, filter)
            taskRequests.launch(
                filter = filter,
                task = task,
                addAccount = request.addAccount,
                openSettings = request.openSettings,
            )?.let {
                posted = it
                taskRequests.awaitTaken(it)
                Timber.i("Taken $it")
            } ?: Timber.i("Nothing to launch for $request")
            savedStateHandle.remove<LaunchRequest>(PENDING_LAUNCH)
        }
    }

    override fun onCleared() {
        posted?.let { taskRequests.cancelLaunch(it) }
    }

    companion object {
        private const val PENDING_LAUNCH = "pending_launch"
    }
}
