package org.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.Place
import org.tasks.data.entity.TagData
import org.tasks.data.entity.Task
import org.tasks.data.entity.TaskAttachment
import org.tasks.filters.CaldavFilter
import org.tasks.filters.TagFilter

class TaskRequestsDraftDestinationTest {
    private val requests = TaskRequests()

    @Test
    fun aDraftInAListRemembersTheListAndTitle() {
        val filter = CaldavFilter(calendar = CaldavCalendar(id = 7), account = CaldavAccount())

        val destination = requests.destination(Task(title = "draft"), filter, "draft")

        assertEquals(0L, destination.taskId)
        assertEquals(7L, destination.listId)
        assertEquals("draft", destination.title)
    }

    @Test
    fun aDraftInATagRemembersTheTag() {
        val destination = requests.destination(Task(), TagFilter(TagData(remoteId = "tag-uuid")), null)

        assertEquals("tag-uuid", destination.tagUuid)
        assertNull(destination.listId)
    }

    @Test
    fun aDraftDestinationFindsItsDraft() {
        val draft = Task(title = "draft")

        val destination = requests.destination(draft, null, null)

        assertEquals("draft", requests.takeDraft(destination.remoteId)?.title)
    }

    @Test
    fun aDraftWithAPlaceSaysSo() {
        val draft = Task().apply { putTransitory(Place.KEY, "home") }

        assertTrue(requests.destination(draft, null, null).draftHasPlaceOrAttachments)
    }

    @Test
    fun aDraftWithSharedAttachmentsSaysSo() {
        val draft = Task().apply { putTransitory(TaskAttachment.KEY, arrayListOf("content://file")) }

        assertTrue(requests.destination(draft, null, null).draftHasPlaceOrAttachments)
    }

    @Test
    fun aDraftWithNoSharedAttachmentsDoesNot() {
        val draft = Task().apply { putTransitory(TaskAttachment.KEY, arrayListOf<String>()) }

        assertFalse(requests.destination(draft, null, null).draftHasPlaceOrAttachments)
    }

    @Test
    fun aDraftInAListKeepsItsPlace() {
        val filter = CaldavFilter(calendar = CaldavCalendar(id = 7), account = CaldavAccount())
        val draft = Task().apply { putTransitory(Place.KEY, "home") }

        val destination = requests.destination(draft, filter, null)

        assertEquals(7L, destination.listId)
        assertTrue(destination.draftHasPlaceOrAttachments)
    }

    @Test
    fun anExistingTaskIgnoresTheFilter() {
        val filter = CaldavFilter(calendar = CaldavCalendar(id = 7), account = CaldavAccount())

        val destination = requests.destination(Task(id = 3, remoteId = "uuid-3"), filter, "title")

        assertEquals(TaskEditDestination(taskId = 3, remoteId = "uuid-3"), destination)
    }
}
