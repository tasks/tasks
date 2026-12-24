package org.tasks.etebase

import org.koin.core.annotation.Provided
import org.tasks.data.entity.CaldavAccount

@Provided
interface EtebaseClientFactory {
    suspend fun forAccount(account: CaldavAccount): EtebaseAccountClient
    suspend fun forUrl(
        url: String,
        username: String,
        password: String?,
        session: String? = null,
        foreground: Boolean = false,
    ): EtebaseAccountClient
}
