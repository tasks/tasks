package org.tasks.board

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.SubtaskTreeRegistry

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
}
