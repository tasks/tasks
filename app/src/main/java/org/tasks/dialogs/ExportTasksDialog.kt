package org.tasks.dialogs

import android.app.Dialog
import android.app.ProgressDialog
import android.content.DialogInterface
import android.os.Bundle
import androidx.fragment.app.DialogFragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.tasks.backup.TasksJsonExporter
import org.tasks.injection.ApplicationScope
import javax.inject.Inject

@AndroidEntryPoint
class ExportTasksDialog : DialogFragment() {
    @Inject lateinit var dialogBuilder: DialogBuilder
    @Inject lateinit var tasksJsonExporter: TasksJsonExporter
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val progressDialog = dialogBuilder.newProgressDialog().apply {
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            progress = 0
            setCancelable(false)
            isIndeterminate = false
        }

        progressDialog.show()
        isCancelable = false
        appScope.launch(Dispatchers.Main.immediate) {
            tasksJsonExporter.exportTasks(
                    activity, TasksJsonExporter.ExportType.EXPORT_TYPE_MANUAL, progressDialog)
        }

        return progressDialog
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)

        parentFragmentManager.setFragmentResult(REQUEST_KEY, Bundle.EMPTY)
    }

    companion object {
        const val REQUEST_KEY = "export_tasks_result"

        fun newExportTasksDialog() = ExportTasksDialog()
    }
}
