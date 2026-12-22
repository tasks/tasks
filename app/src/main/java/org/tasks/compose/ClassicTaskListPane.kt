package org.tasks.compose

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.compose.AndroidFragment
import androidx.fragment.compose.rememberFragmentState
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.todoroo.astrid.activity.MainActivity
import com.todoroo.astrid.activity.MainActivityViewModel
import com.todoroo.astrid.activity.TaskListFragment
import com.todoroo.astrid.activity.TaskListViewModelStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.tasks.TaskRequests
import org.tasks.filters.Filter
import org.tasks.kmp.org.tasks.compose.rememberImeState

class ClassicTaskListPane : TaskListPane {
    @Composable
    override fun Content(filter: Filter, actions: TaskListPaneActions, showMenuButton: Boolean, modifier: Modifier) {
        val activity = LocalActivity.current as ComponentActivity
        val mainViewModel = hiltViewModel<MainActivityViewModel>(viewModelStoreOwner = activity)
        val taskRequests = koinInject<TaskRequests>()
        val currentFilter by rememberUpdatedState(filter)
        val currentActions by rememberUpdatedState(actions)
        viewModel(
            modelClass = TaskListViewModelRelease::class.java,
            factory = TaskListViewModelRelease.Factory(mainViewModel.taskListViewModels),
        )

        LaunchedEffect(filter) {
            mainViewModel.setFilter(filter, mainViewModel.state.value.task)
        }
        LaunchedEffect(mainViewModel) {
            launch {
                mainViewModel.state
                    .map { it.filter }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { if (it != currentFilter) currentActions.onSelectFilter(it) }
            }
            launch {
                mainViewModel.state
                    .map { it.task }
                    .distinctUntilChangedBy { it?.uuid }
                    .drop(1)
                    .filterNotNull()
                    .collect {
                        (activity as? MainActivity)?.finishActionMode()
                        currentActions.onOpenTask(taskRequests.destination(it))
                    }
            }
            launch { mainViewModel.openBoard.collect { currentActions.onBoardClick() } }
            launch {
                mainViewModel.openSearch.collect {
                    (activity as? MainActivity)?.finishActionMode()
                    currentActions.onSearchClick()
                }
            }
        }

        val systemBars = WindowInsets.systemBars.asPaddingValues()
        val keyboardOpen by rememberImeState()
        val insets = PaddingValues(
            top = systemBars.calculateTopPadding(),
            bottom = if (keyboardOpen) 0.dp else systemBars.calculateBottomPadding(),
        )
        key(filter) {
            val fragment = remember { mutableStateOf<TaskListFragment?>(null) }
            AndroidFragment(
                clazz = TaskListFragment::class.java,
                fragmentState = rememberFragmentState(),
                arguments = remember(filter) {
                    Bundle().apply {
                        putParcelable(TaskListFragment.EXTRA_FILTER, filter)
                    }
                },
                modifier = modifier.imePadding(),
            ) { tlf ->
                fragment.value = tlf
                tlf.applyInsets(insets)
                tlf.setNavigationClickListener { currentActions.onMenuClick() }
            }
            LaunchedEffect(fragment.value, insets) {
                fragment.value?.applyInsets(insets)
            }
            LaunchedEffect(fragment.value, showMenuButton) {
                fragment.value?.setMenuButtonVisible(showMenuButton)
            }
        }
    }
}

private class TaskListViewModelRelease(private val store: TaskListViewModelStore) : ViewModel() {
    init {
        store.attach(this)
    }

    override fun onCleared() {
        store.release(this)
    }

    class Factory(private val store: TaskListViewModelStore) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            TaskListViewModelRelease(store) as T
    }
}
