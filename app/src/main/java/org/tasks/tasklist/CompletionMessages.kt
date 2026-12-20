package org.tasks.tasklist

import android.content.Context
import android.content.Intent
import com.todoroo.astrid.api.AstridApiConstants.EXTRAS_OLD_DUE_DATE
import com.todoroo.astrid.api.AstridApiConstants.EXTRAS_OLD_STATUS
import com.todoroo.astrid.api.AstridApiConstants.EXTRAS_TASK_ID
import com.todoroo.astrid.repeats.RepeatTaskHelper
import org.tasks.R
import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Task
import org.tasks.extensions.Context.is24HourFormat
import org.tasks.kmp.org.tasks.time.DateFormatter
import org.tasks.kmp.org.tasks.time.DateStyle
import org.tasks.markdown.MarkdownProvider
import org.tasks.service.TaskCompleter
import timber.log.Timber
import javax.inject.Inject

class CompletionMessage(val text: String, val undo: suspend () -> Unit)

class CompletionMessages @Inject constructor(
    private val taskDao: TaskDao,
    private val taskCompleter: TaskCompleter,
    private val repeatTaskHelper: RepeatTaskHelper,
    private val markdown: MarkdownProvider,
) {
    @Suppress("UNCHECKED_CAST")
    suspend fun create(context: Context, intent: Intent): CompletionMessage? {
        val tasks =
            (intent.getSerializableExtra(EXTRAS_TASK_ID) as? ArrayList<Long>)
                ?.let {
                    Timber.d("Repeating tasks: $it")
                    taskDao.fetch(it)
                }
                ?.filterNot { it.readOnly }
                ?.takeIf { it.isNotEmpty() }
                ?: return null
        val isRecurringCompletion =
            tasks.size == 1 && tasks.first().let { it.isRecurring && !it.isCompleted }
        val oldDueDate = if (isRecurringCompletion) {
            intent.getLongExtra(EXTRAS_OLD_DUE_DATE, 0)
        } else {
            0
        }
        val oldStatuses = intent.getSerializableExtra(EXTRAS_OLD_STATUS) as? HashMap<Long, Int>
            ?: emptyMap()
        return CompletionMessage(
            text = when {
                isRecurringCompletion -> rescheduled(context, tasks.first())
                tasks.size == 1 -> context.getString(R.string.snackbar_task_completed)
                else -> context.getString(R.string.snackbar_tasks_completed, tasks.size)
            },
            undo = {
                val (recurring, notRecurring) = tasks.partition { it.isRecurring }
                recurring.forEach {
                    repeatTaskHelper.undoRepeat(
                        task = it,
                        oldDueDate = oldDueDate,
                        oldStatus = oldStatuses[it.id] ?: Task.Status.NEEDS_ACTION,
                    )
                }
                taskCompleter.setComplete(notRecurring, 0L)
            },
        )
    }

    private suspend fun rescheduled(context: Context, task: Task): String {
        val fullTitle = markdown.markdown(force = true).toMarkdown(task.title)?.toString() ?: ""
        val date = DateFormatter.create(context.is24HourFormat).relativeDateTime(
            task.dueDate,
            DateStyle.LONG,
            lowercase = true
        )
        val title = if (fullTitle.length > MAX_TITLE_LENGTH) {
            fullTitle.take(MAX_TITLE_LENGTH - 1).trimEnd() + "…"
        } else {
            fullTitle
        }
        return context.getString(R.string.repeat_snackbar, title, date)
    }

    companion object {
        private const val MAX_TITLE_LENGTH = 30
    }
}
