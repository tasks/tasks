package org.tasks.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.DatabaseTest
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.ERROR_PAYMENT_REQUIRED
import org.tasks.data.entity.CaldavAccount.Companion.ERROR_UNAUTHORIZED
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_CALDAV
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_TASKS

class TasksSubscriptionTest : DatabaseTest() {
    private val caldavDao = db.caldavDao()

    @Test
    fun aTasksOrgAccountIsASubscription() = runBlocking {
        caldavDao.insert(CaldavAccount(accountType = TYPE_TASKS))

        assertTrue(caldavDao.hasTasksSubscription())
    }

    @Test
    fun aCaldavAccountOnTasksOrgIsASubscription() = runBlocking {
        caldavDao.insert(CaldavAccount(accountType = TYPE_CALDAV, url = "https://caldav.tasks.org/calendars/"))

        assertTrue(caldavDao.hasTasksSubscription())
    }

    @Test
    fun anotherCaldavServerIsNot() = runBlocking {
        caldavDao.insert(CaldavAccount(accountType = TYPE_CALDAV, url = "https://example.com/dav/"))

        assertFalse(caldavDao.hasTasksSubscription())
    }

    @Test
    fun anAccountThatNeedsPaymentIsNot() = runBlocking {
        caldavDao.insert(CaldavAccount(accountType = TYPE_TASKS, error = ERROR_PAYMENT_REQUIRED))

        assertFalse(caldavDao.hasTasksSubscription())
    }

    @Test
    fun aSignedOutAccountIsNot() = runBlocking {
        caldavDao.insert(CaldavAccount(accountType = TYPE_TASKS, error = ERROR_UNAUTHORIZED))

        assertFalse(caldavDao.hasTasksSubscription())
    }

    @Test
    fun theWatchedFlagFollowsTheAccount() = runBlocking {
        val id = caldavDao.insert(CaldavAccount(accountType = TYPE_TASKS))
        withTimeout(5_000) { caldavDao.watchTasksSubscription().first { it } }

        caldavDao.update(caldavDao.getAccount(id)!!.copy(error = ERROR_PAYMENT_REQUIRED))

        assertFalse(withTimeout(5_000) { caldavDao.watchTasksSubscription().first { !it } })
    }
}
