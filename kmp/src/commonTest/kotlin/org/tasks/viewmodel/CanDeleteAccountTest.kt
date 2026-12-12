package org.tasks.viewmodel

import org.tasks.data.entity.CaldavAccount
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CanDeleteAccountTest {
    private val account = CaldavAccount(
        uuid = "uuid",
        username = "google_1",
        password = "secret",
        accountType = CaldavAccount.TYPE_TASKS,
    )

    @Test
    fun aSignedInTasksAccountCanBeDeleted() {
        assertTrue(TasksAccountState(account = account).canDeleteAccount)
    }

    @Test
    fun nothingLoadedCannotBeDeleted() {
        assertFalse(TasksAccountState().canDeleteAccount)
    }

    @Test
    fun aCaldavAccountCannotBeDeleted() {
        assertFalse(TasksAccountState(account = account.copy(accountType = CaldavAccount.TYPE_CALDAV)).canDeleteAccount)
    }

    @Test
    fun anAccountWithoutAUsernameCannotBeDeleted() {
        assertFalse(TasksAccountState(account = account.copy(username = "")).canDeleteAccount)
    }

    @Test
    fun anAccountWithoutAPasswordCannotBeDeleted() {
        assertFalse(TasksAccountState(account = account.copy(password = "")).canDeleteAccount)
    }

    @Test
    fun aSignedOutAccountCannotBeDeleted() {
        assertFalse(
            TasksAccountState(account = account.copy(error = CaldavAccount.ERROR_UNAUTHORIZED)).canDeleteAccount
        )
    }
}
