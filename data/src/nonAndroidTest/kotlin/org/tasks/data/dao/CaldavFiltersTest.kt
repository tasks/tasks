package org.tasks.data.dao

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.runBlocking
import org.tasks.data.db.Database
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Principal
import org.tasks.data.entity.PrincipalAccess
import org.tasks.data.entity.Task
import kotlin.test.Test
import kotlin.test.assertEquals

class CaldavFiltersTest {
    @Test
    fun countsVisibleTasksAndPrincipalsIndependently() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder<Database>()
            .setDriver(BundledSQLiteDriver())
            .addCallback(Database.CALLBACK)
            .build()
        try {
            val dao = db.caldavDao()
            val accountUuid = "account"
            val account = dao.insert(CaldavAccount(uuid = accountUuid, accountType = CaldavAccount.TYPE_CALDAV))
            val shared = CaldavCalendar(uuid = "shared", account = accountUuid)
            dao.insert(shared)
            dao.insert(CaldavCalendar(uuid = "empty", account = accountUuid))
            repeat(3) {
                val principal = db.principalDao().insert(Principal(account = account, href = "/users/$it"))
                db.principalDao().insert(PrincipalAccess(principal = principal, list = shared.id))
            }

            suspend fun add(task: Task, deleted: Long = 0): Long {
                val id = db.taskDao().createNew(task)
                dao.insert(CaldavTask(task = id, calendar = shared.uuid, deleted = deleted))
                return id
            }

            val visible = add(Task())
            dao.insert(CaldavTask(task = visible, calendar = shared.uuid))
            add(Task(hideUntil = 99))
            add(Task(hideUntil = 100))
            add(Task(completionDate = 1))
            add(Task(deletionDate = 1))
            add(Task(), deleted = 1)

            val filters = dao.getCaldavFilters(accountUuid, now = 100)
            assertEquals(
                mapOf("shared" to (2 to 3), "empty" to (0 to 0)),
                filters.associate { requireNotNull(it.caldavCalendar.uuid) to (it.count to it.principals) },
            )
        } finally {
            db.close()
        }
    }
}
