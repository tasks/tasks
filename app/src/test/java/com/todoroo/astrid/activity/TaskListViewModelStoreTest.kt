package com.todoroo.astrid.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.filters.CaldavFilter
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar

class TaskListViewModelStoreTest {
    private val store = TaskListViewModelStore()
    private val inbox = filter("inbox")
    private val work = filter("work")

    @Test
    fun theSameListGetsItsViewModelBack() {
        val first = viewModel(inbox)

        assertSame(first, viewModel(inbox.copy()))
        assertFalse(first.cleared)
    }

    @Test
    fun anotherListClearsThePreviousOne() {
        val first = viewModel(inbox)

        val second = viewModel(work)

        assertTrue(first.cleared)
        assertFalse(second.cleared)
    }

    @Test
    fun clearingDropsTheViewModel() {
        val first = viewModel(inbox)

        store.clear()

        assertTrue(first.cleared)
        assertFalse(viewModel(inbox).cleared)
    }

    @Test
    fun releasingDropsTheViewModel() {
        val holder = Any()
        store.attach(holder)
        val first = viewModel(inbox)

        store.release(holder)

        assertTrue(first.cleared)
    }

    @Test
    fun anEarlierHolderCannotReleaseTheViewModel() {
        val earlier = Any()
        store.attach(earlier)
        store.attach(Any())
        val first = viewModel(inbox)

        store.release(earlier)

        assertFalse(first.cleared)
    }

    private fun viewModel(filter: CaldavFilter): Probe =
        ViewModelProvider.create(store.ownerFor(filter), ProbeFactory)[Probe::class.java]

    private fun filter(uuid: String) = CaldavFilter(
        calendar = CaldavCalendar(uuid = uuid),
        account = CaldavAccount(),
    )

    class Probe : ViewModel() {
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    private object ProbeFactory : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = Probe() as T
    }
}
