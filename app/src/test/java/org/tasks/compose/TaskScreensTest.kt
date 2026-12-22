package org.tasks.compose

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.tasks.TaskEditDestination
import org.tasks.preferences.Preferences

class TaskScreensTest {
    private val preferences: Preferences = mock()
    private val taskScreens = TaskScreens(preferences)

    private fun enable(enabled: Boolean) = preferences.stub {
        on { useNewTaskScreens } doReturn enabled
    }

    private val existingTask = TaskEditDestination(taskId = 7, remoteId = "abc")
    private val newTask = TaskEditDestination(taskId = 0, remoteId = "new")

    @Test
    fun classicScreensByDefault() {
        enable(false)
        assertFalse(taskScreens.useNewTaskList)
        assertFalse(taskScreens.useNewEditor(existingTask))
        assertFalse(taskScreens.useNewEditor(newTask))
    }

    @Test
    fun subtaskDraftsAlwaysUseNewEditor() {
        enable(false)
        assertTrue(taskScreens.useNewEditor(existingTask.copy(isSubtaskDraft = true)))
    }

    @Test
    fun newScreensWhenEnabled() {
        enable(true)
        assertTrue(taskScreens.useNewTaskList)
        assertTrue(taskScreens.useNewEditor(existingTask))
    }

    @Test
    fun newTaskUsesNewEditor() {
        enable(true)
        assertTrue(taskScreens.useNewEditor(newTask))
    }

    @Test
    fun draftWithPlaceOrAttachmentsUsesClassicEditor() {
        enable(true)
        assertFalse(taskScreens.useNewEditor(newTask.copy(draftHasPlaceOrAttachments = true)))
    }
}
