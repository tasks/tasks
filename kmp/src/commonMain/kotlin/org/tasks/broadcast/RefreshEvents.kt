package org.tasks.broadcast

import kotlinx.coroutines.flow.Flow

interface RefreshEvents {
    val refreshes: Flow<Unit>
}
