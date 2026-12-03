package org.tasks.dialogs

import android.app.Dialog
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tasks.data.dao.TaskDao
import org.tasks.data.TaskSaver
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.tasks.R
import org.tasks.compose.edit.Priority
import org.tasks.data.entity.Task
import org.tasks.databinding.DialogPriorityPickerBinding
import org.tasks.injection.ApplicationScope
import javax.inject.Inject

@AndroidEntryPoint
class PriorityPicker : DialogFragment() {

    @Inject lateinit var taskDao: TaskDao
    @Inject lateinit var taskSaver: TaskSaver
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    private val taskIds: LongArray
        get() = arguments?.getLongArray(EXTRA_TASKS) ?: longArrayOf()

    companion object {
        const val EXTRA_TASKS = "extra_tasks"

        fun newPriorityPicker(tasks: List<Task>): PriorityPicker {
            val bundle = Bundle()
            bundle.putLongArray(EXTRA_TASKS, tasks.map { it.id }.toLongArray())
            val fragment = PriorityPicker()
            fragment.arguments = bundle
            return fragment
        }
    }

    private val priorityPickerViewModel: PriorityPickerViewModel by viewModels()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return requireActivity().let { fragmentActivity ->
            val inflater = fragmentActivity.layoutInflater
            val binding = DialogPriorityPickerBinding.inflate(inflater, null, false)
            binding.priorityRow.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            binding.priorityRow.setContent { Priority(selected = priorityPickerViewModel.priority.collectAsStateWithLifecycle().value,
                onClick = { priorityPickerViewModel.setPriority( it ) }) }
            val builder = AlertDialog.Builder(fragmentActivity)
                .setTitle(R.string.change_priority)
                .setView(binding.root)

            builder.setNegativeButton(R.string.cancel) { _, _ ->

            }
            builder.setPositiveButton(R.string.ok) { _, _ ->
                changePriority()
            }
            builder.create()
        }
    }

    private fun changePriority() {
        val ids = taskIds.toList()
        val priority = priorityPickerViewModel.priority.value
        appScope.launch {
            taskDao
                .fetch(ids)
                .forEach {
                    taskSaver.save(it.copy(priority = priority), it)
                }
        }
        dismiss()
    }

}
