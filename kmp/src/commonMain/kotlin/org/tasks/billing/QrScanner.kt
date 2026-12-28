package org.tasks.billing

import org.koin.core.annotation.Provided

@Provided
interface QrScanner {
    suspend fun scan(): String?
}
