package org.tasks.board

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.TaskEditDestination
import org.tasks.data.SubtaskTreeRegistry
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.TagData
import org.tasks.filters.CaldavFilter
import org.tasks.filters.TagFilter

class BoardEditorStateTest {
    private val owner = object : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
    }
    private val states = object : SaveableStateHolder {
        @androidx.compose.runtime.Composable
        override fun SaveableStateProvider(key: Any, content: @androidx.compose.runtime.Composable () -> Unit) = content()
        override fun removeState(key: Any) {}
    }
    private val filterKey = mutableStateOf<String?>(null)
    private val editors = BoardEditorState(
        backStack = NavBackStack<NavKey>(),
        stores = ViewModelStoreProvider(owner, parentKey = "test"),
        states = states,
        subtaskTrees = SubtaskTreeRegistry(),
        filterKey = filterKey,
    )

    @Test
    fun firstListKeepsRestoredEditors() {
        editors.openFromBoard(1, "uuid-1")

        editors.showingFilter("list-a")

        assertTrue(editors.isOpen)
    }

    @Test
    fun sameListKeepsEditorsOpen() {
        editors.showingFilter("list-a")
        editors.openFromBoard(1, "uuid-1")

        editors.showingFilter("list-a")

        assertTrue(editors.isOpen)
    }

    @Test
    fun changingListClosesEditors() {
        editors.showingFilter("list-a")
        editors.openFromBoard(1, "uuid-1")

        editors.showingFilter("list-b")

        assertFalse(editors.isOpen)
    }

    @Test
    fun newTaskInAListTargetsThatList() {
        editors.openNew(CaldavFilter(calendar = CaldavCalendar(id = 7), account = CaldavAccount()))

        val destination = editors.backStack.single() as TaskEditDestination
        assertEquals(0L, destination.taskId)
        assertEquals(7L, destination.listId)
        assertNull(destination.tagUuid)
    }

    @Test
    fun newTaskInATagTargetsThatTag() {
        editors.openNew(TagFilter(TagData(remoteId = "tag-uuid")))

        val destination = editors.backStack.single() as TaskEditDestination
        assertEquals("tag-uuid", destination.tagUuid)
        assertNull(destination.listId)
    }

    @Test
    fun newTaskReplacesTheOpenEditor() {
        editors.openFromBoard(1, "uuid-1")

        editors.openNew(CaldavFilter(calendar = CaldavCalendar(id = 7), account = CaldavAccount()))

        assertEquals(0L, (editors.backStack.single() as TaskEditDestination).taskId)
    }

    @Test
    fun eachNewTaskGetsItsOwnIdentity() {
        val filter = TagFilter(TagData(remoteId = "tag-uuid"))
        editors.openNew(filter)
        val first = editors.backStack.single() as TaskEditDestination

        editors.openNew(filter)

        assertNotEquals(first.remoteId, (editors.backStack.single() as TaskEditDestination).remoteId)
    }

    @Test
    fun draftKeepsItsOwnIdentityAndTargetsNoBoardList() {
        editors.openFromBoard(1, "uuid-1")

        editors.openDraft("draft-uuid")

        val destination = editors.backStack.single() as TaskEditDestination
        assertEquals(0L, destination.taskId)
        assertEquals("draft-uuid", destination.remoteId)
        assertNull(destination.listId)
        assertNull(destination.tagUuid)
    }

    @Test
    fun openRemoteIdsTracksTheEditorBackStack() {
        editors.openFromBoard(1, "uuid-1")
        editors.openSubtask(2, "uuid-2", isDraft = false)

        assertEquals(setOf("uuid-1", "uuid-2"), editors.openRemoteIds)

        editors.clear()

        assertTrue(editors.openRemoteIds.isEmpty())
    }
}
