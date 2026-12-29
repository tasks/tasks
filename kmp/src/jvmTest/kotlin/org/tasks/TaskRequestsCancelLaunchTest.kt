package org.tasks

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.entity.Task

class TaskRequestsCancelLaunchTest {
    private val requests = TaskRequests()

    @Test
    fun aCancelledLaunchIsNotDeliveredLater() = runBlocking {
        val launch = requests.launch(openSettings = true)!!

        requests.cancelLaunch(launch)

        assertNull(withTimeoutOrNull(100) { requests.launchRequests.first() })
    }

    @Test
    fun aCancelledLaunchCannotBeConsumed() {
        val launch = requests.launch(openSettings = true)!!

        requests.cancelLaunch(launch)

        assertFalse(requests.consume(launch))
    }

    @Test
    fun aPendingNewTaskLaunchKeepsItsDraft() {
        val launch = requests.launch(task = Task(title = "draft"))!!

        assertNotNull(requests.takeDraft(launch.task!!.remoteId))
    }

    @Test
    fun cancellingANewTaskLaunchDropsItsDraft() {
        val launch = requests.launch(task = Task(title = "draft"))!!

        requests.cancelLaunch(launch)

        assertNull(requests.takeDraft(launch.task!!.remoteId))
    }

    @Test
    fun cancellingAReplacedLaunchLeavesTheNewerOne() = runBlocking {
        val older = requests.launch(openSettings = true)!!
        val newer = requests.launch(task = Task(title = "newer"))!!

        requests.cancelLaunch(older)

        assertSame(newer, requests.launchRequests.first())
        assertNotNull(requests.takeDraft(newer.task!!.remoteId))
    }

    @Test
    fun cancellingAConsumedLaunchLeavesTheNextOne() = runBlocking {
        val first = requests.launch(openSettings = true)!!
        assertTrue(requests.consume(first))
        val next = requests.launch(task = Task(title = "next"))!!

        requests.cancelLaunch(first)

        assertSame(next, requests.launchRequests.first())
        assertNotNull(requests.takeDraft(next.task!!.remoteId))
    }

    @Test
    fun aPendingLaunchIsNotTaken() = runBlocking {
        val launch = requests.launch(openSettings = true)!!

        assertNull(withTimeoutOrNull(100) { requests.awaitTaken(launch) })
    }

    @Test
    fun aConsumedLaunchIsTaken() = runBlocking {
        val launch = requests.launch(openSettings = true)!!

        assertTrue(requests.consume(launch))

        assertNotNull(withTimeoutOrNull(100) { requests.awaitTaken(launch) })
    }

    @Test
    fun aReplacedLaunchIsTaken() = runBlocking {
        val older = requests.launch(openSettings = true)!!

        requests.launch(addAccount = true)

        assertNotNull(withTimeoutOrNull(100) { requests.awaitTaken(older) })
    }

    @Test
    fun aLaunchWithNothingToDoIsNotPosted() {
        assertNull(requests.launch())
    }
}
