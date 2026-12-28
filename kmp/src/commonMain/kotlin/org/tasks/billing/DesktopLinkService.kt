package org.tasks.billing

import org.koin.core.annotation.Provided

@Provided
interface DesktopLinkService {
    suspend fun confirmLink(code: String): Boolean
}
