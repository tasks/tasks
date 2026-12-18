package org.tasks.notifications

import androidx.work.impl.utils.SynchronousExecutor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.tasks.Freeze
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import java.util.concurrent.Executor

@ExperimentalCoroutinesApi
class ThrottleTest {
    private lateinit var sleep: ArrayList<Long>
    private lateinit var throttle: Throttle

    @Before
    fun setUp() {
        sleep = ArrayList()
    }

    @Test
    fun dontThrottle() {
        throttle = Throttle(3, executor = SynchronousExecutor()) { sleep.add(it) }
        val now = currentTimeMillis()
        runAt(now)
        runAt(now)
        runAt(now)
        runAt(now + 1000)
        assertTrue(sleep.isEmpty())
    }

    @Test
    fun throttleForOneMillisecond() {
        throttle = Throttle(3, executor = SynchronousExecutor()) { sleep.add(it) }
        val now = currentTimeMillis()
        runAt(now)
        runAt(now)
        runAt(now)
        runAt(now + 999)
        assertEquals(arrayListOf(1L), sleep)
    }

    @Test
    fun throttleForOneSecond() {
        throttle = Throttle(3, executor = SynchronousExecutor()) { sleep.add(it) }
        val now = currentTimeMillis()
        runAt(now)
        runAt(now)
        runAt(now)
        runAt(now)
        assertEquals(arrayListOf(1000L), sleep)
    }

    @Test
    fun throttleMultiple() {
        throttle = Throttle(3, executor = SynchronousExecutor()) { sleep.add(it) }
        val now = currentTimeMillis()
        runAt(now)
        runAt(now + 200)
        runAt(now + 600)
        runAt(now + 700)
        assertEquals(arrayListOf(300L), sleep)
        runAt(now + 750)
        assertEquals(arrayListOf(300L, 450L), sleep)
    }

    @Test
    fun waitingDuplicatesRunOnceWithTheLatestRequest() {
        val executor = QueuedExecutor()
        throttle = Throttle(3, executor = executor) { sleep.add(it) }
        val ran = ArrayList<Int>()

        (1..5).forEach { i -> throttle.run("key") { ran.add(i) } }
        executor.drain()

        assertEquals(listOf(5), ran)
    }

    @Test
    fun droppedDuplicatesDontCountAgainstTheRate() {
        val executor = QueuedExecutor()
        throttle = Throttle(2, executor = executor) { sleep.add(it) }
        val now = currentTimeMillis()

        Freeze.freezeAt(now) {
            repeat(100) { throttle.run("key") {} }
            throttle.run("other") {}
            executor.drain()
        }

        assertTrue(sleep.isEmpty())
    }

    @Test
    fun aRequestAfterTheLastOneRanIsNotDropped() {
        val executor = QueuedExecutor()
        throttle = Throttle(3, executor = executor) { sleep.add(it) }
        val ran = ArrayList<Int>()

        throttle.run("key") { ran.add(1) }
        executor.drain()
        throttle.run("key") { ran.add(2) }
        executor.drain()

        assertEquals(listOf(1, 2), ran)
    }

    @Test
    fun differentKeysAreNotMerged() {
        val executor = QueuedExecutor()
        throttle = Throttle(3, executor = executor) { sleep.add(it) }
        val ran = ArrayList<String>()

        throttle.run("a") { ran.add("a") }
        throttle.run("b") { ran.add("b") }
        executor.drain()

        assertEquals(listOf("a", "b"), ran)
    }

    private class QueuedExecutor : Executor {
        private val queue = ArrayDeque<Runnable>()

        override fun execute(command: Runnable) {
            queue.addLast(command)
        }

        fun drain() {
            while (queue.isNotEmpty()) {
                queue.removeFirst().run()
            }
        }
    }

    private fun runAt(millis: Long) {
        Freeze.freezeAt(millis) { throttle.run {} }
    }
}