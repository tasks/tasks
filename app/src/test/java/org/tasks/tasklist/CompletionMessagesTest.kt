package org.tasks.tasklist

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.todoroo.astrid.api.AstridApiConstants.EXTRAS_OLD_DUE_DATE
import com.todoroo.astrid.api.AstridApiConstants.EXTRAS_OLD_STATUS
import com.todoroo.astrid.api.AstridApiConstants.EXTRAS_TASK_ID
import com.todoroo.astrid.repeats.RepeatTaskHelper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyBoolean
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyBlocking
import org.robolectric.RobolectricTestRunner
import org.tasks.data.dao.TaskDao
import org.tasks.data.entity.Task
import org.tasks.markdown.Markdown
import org.tasks.markdown.MarkdownProvider
import org.tasks.service.TaskCompleter

@RunWith(RobolectricTestRunner::class)
class CompletionMessagesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val taskCompleter: TaskCompleter = mock()
    private val repeatTaskHelper: RepeatTaskHelper = mock()

    private suspend fun create(
        vararg tasks: Task,
        oldDueDate: Long = 0,
        oldStatuses: Map<Long, Int> = emptyMap(),
    ): CompletionMessage? {
        val taskDao: TaskDao = mock {
            onBlocking { fetch(any<List<Long>>()) } doReturn tasks.toList()
        }
        val plainText: Markdown = mock {
            on { toMarkdown(any<String>()) } doAnswer { it.getArgument<String>(0) }
        }
        val markdown: MarkdownProvider = mock {
            on { markdown(anyBoolean(), anyBoolean()) } doReturn plainText
        }
        return CompletionMessages(taskDao, taskCompleter, repeatTaskHelper, markdown).create(
            context,
            Intent()
                .putExtra(EXTRAS_TASK_ID, ArrayList(tasks.map { it.id }))
                .putExtra(EXTRAS_OLD_DUE_DATE, oldDueDate)
                .putExtra(EXTRAS_OLD_STATUS, HashMap(oldStatuses)),
        )
    }

    @Test
    fun undoUncompletesTheTask() = runTest {
        val task = Task(id = 1, title = "milk", completionDate = 1)

        val message = create(task)!!
        message.undo()

        assertEquals("Task completed", message.text)
        verifyBlocking(taskCompleter) { setComplete(listOf(task), 0L) }
    }

    @Test
    fun countsSeveralTasks() = runTest {
        val message = create(
            Task(id = 1, completionDate = 1),
            Task(id = 2, completionDate = 1),
        )

        assertEquals("2 tasks completed", message!!.text)
    }

    @Test
    fun undoPutsARepeatingTaskBack() = runTest {
        val task = Task(id = 1, title = "water the plants", dueDate = 2_000_000_000_000, recurrence = "FREQ=DAILY")

        val message = create(task, oldDueDate = 1_900_000_000_000, oldStatuses = mapOf(1L to Task.Status.IN_PROCESS))!!
        message.undo()

        assertTrue(message.text, message.text.startsWith("water the plants rescheduled for "))
        verifyBlocking(repeatTaskHelper) { undoRepeat(task, 1_900_000_000_000, Task.Status.IN_PROCESS) }
    }

    @Test
    fun saysNothingAboutReadOnlyTasks() = runTest {
        assertNull(create(Task(id = 1, completionDate = 1, readOnly = true)))
    }
}
