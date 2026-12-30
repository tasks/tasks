package org.tasks.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.filters.CaldavFilter
import org.tasks.resources.getString
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.default_list

private val mutex = Mutex()

suspend fun CaldavDao.getOrCreateDefaultListFilter(uuid: String?): CaldavFilter =
    firstWritableListFilter(uuid)
        ?: getLocalList().let {
            CaldavFilter(calendar = it, account = getAccountByUuid(it.account!!)!!)
        }

private suspend fun CaldavDao.firstWritableListFilter(uuid: String?): CaldavFilter? =
    uuid?.let { getCalendarByUuid(it) }?.takeUnless { it.readOnly() }?.let { toFilter(it) }
        ?: getCalendars().filterNot { it.readOnly() }.firstNotNullOfOrNull { toFilter(it) }

private suspend fun CaldavDao.toFilter(calendar: CaldavCalendar): CaldavFilter? =
    calendar.account
        ?.let { getAccountByUuid(it) }
        ?.let { CaldavFilter(calendar = calendar, account = it) }

suspend fun CaldavDao.newLocalAccount(): CaldavAccount = mutex.withLock {
    newLocalAccountUnsafe()
}

suspend fun CaldavDao.getLocalList() = mutex.withLock {
    getLocalList(getLocalAccount())
}

suspend fun CaldavDao.getLocalAccount() =
    getAccounts(CaldavAccount.TYPE_LOCAL).firstOrNull() ?: newLocalAccountUnsafe()

suspend fun CaldavDao.getOrCreateLocalAccount(): CaldavAccount = mutex.withLock {
    getAccounts(CaldavAccount.TYPE_LOCAL).firstOrNull()
        ?: CaldavAccount(
            accountType = CaldavAccount.TYPE_LOCAL,
            uuid = UUIDHelper.newUUID(),
        ).let { it.copy(id = insert(it)) }
}

private suspend fun CaldavDao.newLocalAccountUnsafe(): CaldavAccount {
    val account = CaldavAccount(
        accountType = CaldavAccount.TYPE_LOCAL,
        uuid = UUIDHelper.newUUID(),
    )
        .let { it.copy(id = insert(it)) }
    getLocalList(account)
    return account
}

private suspend fun CaldavDao.getLocalList(account: CaldavAccount): CaldavCalendar =
    getCalendarsByAccount(account.uuid!!).getOrNull(0)
        ?: CaldavCalendar(
            name = getString(Res.string.default_list),
            uuid = UUIDHelper.newUUID(),
            account = account.uuid,
        ).apply {
            insert(this)
        }

suspend fun CaldavDao.getAccountForNewList(
    tasksAccountDataRepository: TasksAccountDataRepository,
): CaldavAccount? {
    val isTasksGuest = tasksAccountDataRepository.getAccountResponse()?.guest == true
    return getAccounts().firstOrNull { !it.isOpenTasks && !(it.isTasksOrg && isTasksGuest) }
}

suspend fun CaldavDao.getOrCreateAccountForNewList(
    tasksAccountDataRepository: TasksAccountDataRepository,
): CaldavAccount = getAccountForNewList(tasksAccountDataRepository) ?: getOrCreateLocalAccount()

fun CaldavDao.watchTasksSubscription(): Flow<Boolean> =
    watchAccounts()
        .map { accounts -> accounts.any { it.isTasksSubscription } }
        .distinctUntilChanged()

suspend fun CaldavDao.hasTasksSubscription(): Boolean =
    getAccounts(CaldavAccount.TYPE_TASKS, CaldavAccount.TYPE_CALDAV).any { it.isTasksSubscription }
