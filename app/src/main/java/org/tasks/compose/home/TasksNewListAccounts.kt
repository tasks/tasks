package org.tasks.compose.home

import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.getOrCreateLocalAccount
import timber.log.Timber
import javax.inject.Inject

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
            Timber.e(e, "Failed to check guest status")
            false
        }

    override suspend fun refreshTasksGuest(): Boolean? =
        try {
            accountDataRepository.fetchAndCache()?.guest
        } catch (e: Exception) {
            Timber.e(e, "Failed to refresh guest status")
            null
        }
}
