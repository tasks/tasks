package org.tasks.data

import co.touchlab.kermit.Logger
import jakarta.inject.Inject
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_OPENTASKS

interface NewListAccounts {
    suspend fun getAccount(id: Long): CaldavAccount?
    suspend fun isTasksGuest(): Boolean
    suspend fun refreshTasksGuest(): Boolean?
    suspend fun getOrCreateLocalAccount(): CaldavAccount
}

sealed interface NewListAction {
    data class OpenInTaskApp(val app: OpenTaskApp) : NewListAction
    data class GuestUpgrade(val account: CaldavAccount) : NewListAction
    data class ListSettings(val account: CaldavAccount) : NewListAction
    data object Unavailable : NewListAction
}

suspend fun NewListAccounts.newListAction(
    account: CaldavAccount,
    checkGuest: Boolean = true,
): NewListAction = when {
    account.accountType == TYPE_OPENTASKS ->
        account.openTaskApp?.let { NewListAction.OpenInTaskApp(it) } ?: NewListAction.Unavailable
    checkGuest && account.isTasksOrg && isTasksGuest() -> NewListAction.GuestUpgrade(account)
    else -> NewListAction.ListSettings(account)
}

class TasksNewListAccounts @Inject constructor(
    private val caldavDao: CaldavDao,
    private val accountDataRepository: TasksAccountDataRepository,
) : NewListAccounts {
    override suspend fun getAccount(id: Long): CaldavAccount? = caldavDao.getAccount(id)

    override suspend fun getOrCreateLocalAccount(): CaldavAccount = caldavDao.getOrCreateLocalAccount()

    override suspend fun isTasksGuest(): Boolean =
        try {
            val response = accountDataRepository.getAccountResponse()
                ?: accountDataRepository.fetchAndCache()
            response?.guest ?: false
        } catch (e: Exception) {
            log.e(e) { "Failed to check guest status" }
            false
        }

    override suspend fun refreshTasksGuest(): Boolean? =
        try {
            accountDataRepository.fetchAndCache()?.guest
        } catch (e: Exception) {
            log.e(e) { "Failed to refresh guest status" }
            null
        }

    companion object {
        private val log = Logger.withTag("TasksNewListAccounts")
    }
}
