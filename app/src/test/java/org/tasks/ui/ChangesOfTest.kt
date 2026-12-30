package org.tasks.ui

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ChangesOfTest {
    private val refreshes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var pro = false

    @Test
    fun reportsAChangeSinceSubscribing() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<Boolean>()
        val job = launch { refreshes.changesOf { pro }.toList(seen) }

        pro = true
        refreshes.emit(Unit)

        assertEquals(listOf(true), seen)
        job.cancel()
    }

    @Test
    fun ignoresRefreshesThatChangeNothing() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<Boolean>()
        val job = launch { refreshes.changesOf { pro }.toList(seen) }

        refreshes.emit(Unit)
        refreshes.emit(Unit)

        assertEquals(emptyList<Boolean>(), seen)
        job.cancel()
    }

    @Test
    fun reportsEachChange() = runTest(UnconfinedTestDispatcher()) {
        val seen = mutableListOf<Boolean>()
        val job = launch { refreshes.changesOf { pro }.toList(seen) }

        pro = true
        refreshes.emit(Unit)
        pro = false
        refreshes.emit(Unit)

        assertEquals(listOf(true, false), seen)
        job.cancel()
    }
}
