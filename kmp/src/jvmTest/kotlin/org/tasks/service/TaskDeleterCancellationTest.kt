package org.tasks.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.mock
import org.tasks.DatabaseTest
import org.tasks.InMemoryDataStore
import org.tasks.caldav.VtodoCache
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.preferences.TasksPreferences

class TaskDeleterCancellationTest : DatabaseTest() {

    private val caldavDao = db.caldavDao()
    private val started = CompletableDeferred<Unit>()
    private val gate = CompletableDeferred<Unit>()
    private val vtodoCache = mock<VtodoCache> {
        onBlocking { delete(any<CaldavAccount>()) } doSuspendableAnswer { pause() }
        onBlocking { delete(any<CaldavCalendar>()) } doSuspendableAnswer { pause() }
    }
    private val taskDeleter = newDeleter(object : TaskCleanup {})

    private fun newDeleter(cleanup: TaskCleanup) = TaskDeleter(
        deletionDao = db.deletionDao(),
        taskDao = db.taskDao(),
        caldavDao = caldavDao,
        refreshBroadcaster = mock(),
        vtodoCache = vtodoCache,
        tasksPreferences = TasksPreferences(InMemoryDataStore()),
        taskCleanup = cleanup,
    )

    @Test
    fun anAccountDeleteFinishesWhenItsCallerIsCancelled() = runBlocking {
        val account = insertAccount()

        cancelPartway { taskDeleter.delete(account) }

        assertNull(caldavDao.getAccount(account.id))
    }

    @Test
    fun cancellingDuringDisconnectStillFinishesAccountDeletion() = runBlocking {
        val account = insertAccount()
        var disconnected = false
        val deleter = newDeleter(object : TaskCleanup {
            override suspend fun disconnect(account: CaldavAccount) {
                pause()
                disconnected = true
            }
        })

        assertFalse(cancelPartway { deleter.delete(account) })
        assertTrue(disconnected)
        assertNull(caldavDao.getAccount(account.id))
    }

    @Test
    fun aListDeleteFinishesWhenItsCallerIsCancelled() = runBlocking {
        val account = insertAccount()
        caldavDao.insert(CaldavCalendar(account = account.uuid, uuid = "calendar-uuid", name = "List"))
        val calendar = caldavDao.getCalendarsByAccount(account.uuid!!).single()

        cancelPartway { taskDeleter.delete(calendar) }

        assertEquals(emptyList<CaldavCalendar>(), caldavDao.getCalendarsByAccount(account.uuid!!))
    }

    @Test
    fun aCancelledCallerStopsAfterAnAccountDelete() = runBlocking {
        val account = insertAccount()

        assertFalse(cancelPartway { taskDeleter.delete(account) })
    }

    @Test
    fun aCancelledCallerStopsAfterAListDelete() = runBlocking {
        val account = insertAccount()
        caldavDao.insert(CaldavCalendar(account = account.uuid, uuid = "calendar-uuid", name = "List"))
        val calendar = caldavDao.getCalendarsByAccount(account.uuid!!).single()

        assertFalse(cancelPartway { taskDeleter.delete(calendar) })
    }

    private suspend fun cancelPartway(delete: suspend () -> Unit) = kotlinx.coroutines.coroutineScope {
        var continued = false
        val job = launch {
            delete()
            continued = true
        }
        started.await()
        job.cancel()
        gate.complete(Unit)
        job.join()
        continued
    }

    private suspend fun pause() {
        started.complete(Unit)
        gate.await()
    }

    private suspend fun insertAccount(): CaldavAccount {
        val account = CaldavAccount(
            uuid = "account-uuid",
            name = "CalDAV",
            accountType = CaldavAccount.TYPE_CALDAV,
        )
        return caldavDao.getAccount(caldavDao.insert(account))!!
    }
}
