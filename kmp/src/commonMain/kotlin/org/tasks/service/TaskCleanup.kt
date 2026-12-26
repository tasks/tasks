package org.tasks.service

import org.tasks.data.entity.CaldavAccount

interface TaskCleanup {
    suspend fun disconnect(account: CaldavAccount) {}
    suspend fun cleanup(tasks: List<Long>) {}
}
