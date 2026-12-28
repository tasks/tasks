package org.tasks.sync.microsoft

import org.koin.core.annotation.Provided
import org.tasks.data.entity.CaldavAccount

@Provided
interface MicrosoftClientProvider {
    suspend fun getService(account: CaldavAccount): MicrosoftService

    suspend fun hasCredentials(account: CaldavAccount): Boolean
}
