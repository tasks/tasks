package org.tasks.compose

import android.os.Bundle
import android.view.Choreographer
import android.view.View
import android.view.ViewTreeObserver
import androidx.core.view.doOnAttach
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.fragment.compose.AndroidFragment
import androidx.fragment.compose.rememberFragmentState
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.todoroo.astrid.activity.MainActivityViewModel
import com.todoroo.astrid.activity.TaskEditFragment
import com.todoroo.astrid.service.TaskCreator
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import org.tasks.TaskEditDestination
import org.tasks.TaskRequests
import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Task
import org.tasks.filters.Filter

class ClassicTaskEditPane(
    private val destination: TaskEditDestination,
    private val taskDao: TaskDao,
    private val taskCreator: TaskCreator,
) : TaskEditPane {
    @Composable
    override fun Content(
        filter: Filter?,
        onClose: () -> Unit,
        onOpenTask: (TaskEditDestination) -> Unit,
        onReady: () -> Unit,
        modifier: Modifier,
        backHandlerEnabled: Boolean,
    ) {
        val activity = LocalActivity.current as ComponentActivity
        val mainViewModel = hiltViewModel<MainActivityViewModel>(viewModelStoreOwner = activity)
        val taskRequests = koinInject<TaskRequests>()
        val currentFilter by rememberUpdatedState(filter)
        val currentOnClose by rememberUpdatedState(onClose)
        val currentOnOpenTask by rememberUpdatedState(onOpenTask)
        val currentOnReady by rememberUpdatedState(onReady)
        var task by rememberSaveable { mutableStateOf<Task?>(null) }
        LaunchedEffect(Unit) {
            if (task == null) {
                task = load(taskRequests, currentFilter) ?: return@LaunchedEffect currentOnClose()
            }
        }
        var attached by remember { mutableStateOf(false) }
        BackHandler(enabled = backHandlerEnabled && !attached) {}
        val loaded = task ?: return
        LaunchedEffect(loaded.uuid) {
            mainViewModel.setTask(loaded)
            mainViewModel.state
                .map { it.task }
                .dropWhile { it?.uuid != loaded.uuid }
                .filter { it?.uuid != loaded.uuid }
                .collect { next ->
                    if (next == null) {
                        currentOnClose()
                    } else {
                        currentOnOpenTask(taskRequests.destination(next))
                    }
                }
        }
        DisposableEffect(backHandlerEnabled) {
            mainViewModel.setEditorBackEnabled(backHandlerEnabled)
            onDispose { mainViewModel.setEditorBackEnabled(true) }
        }
        DisposableEffect(loaded.uuid) {
            onDispose {
                taskRequests.takeDraft(loaded.uuid)
                if (mainViewModel.state.value.task?.uuid == loaded.uuid) {
                    mainViewModel.setTask(null)
                }
            }
        }
        val revealing = remember(loaded.uuid) { mutableSetOf<View>() }
        AndroidFragment(
            clazz = TaskEditFragment::class.java,
            fragmentState = rememberFragmentState(),
            arguments = remember(loaded) {
                Bundle().apply { putParcelable(TaskEditFragment.EXTRA_TASK, loaded) }
            },
            modifier = modifier,
            onUpdate = { fragment ->
                fragment.viewLifecycleOwnerLiveData.observe(fragment) { owner ->
                    val view = fragment.view
                    if (owner == null || view == null) return@observe
                    view.doOnAttach { attached = true }
                    if (revealing.add(view)) {
                        view.alpha = 0f
                        view.revealAfterFirstDraw {
                            view.alpha = 1f
                            currentOnReady()
                        }
                    }
                }
            },
        )
    }

    private suspend fun load(taskRequests: TaskRequests, filter: Filter?): Task? = when {
        destination.taskId > 0 -> taskDao.fetch(destination.taskId)
        else -> taskRequests.takeDraft(destination.remoteId)
            ?: taskCreator.createWithValues(filter, destination.title, parseTitle = false).apply {
                remoteId = destination.remoteId
            }
    }
}

private fun View.revealAfterFirstDraw(onRevealed: () -> Unit) {
    val listener = object : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        override fun onPreDraw(): Boolean {
            viewTreeObserver.removeOnPreDrawListener(this)
            removeOnAttachStateChangeListener(this)
            Choreographer.getInstance().postFrameCallback { onRevealed() }
            return true
        }

        override fun onViewAttachedToWindow(v: View) {
            viewTreeObserver.addOnPreDrawListener(this)
        }

        override fun onViewDetachedFromWindow(v: View) {
            viewTreeObserver.removeOnPreDrawListener(this)
        }
    }
    addOnAttachStateChangeListener(listener)
    if (isAttachedToWindow) viewTreeObserver.addOnPreDrawListener(listener)
}
