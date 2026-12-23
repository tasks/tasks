package org.tasks.billing

enum class PlayRestoreOutcome {
    Restored,
    NothingToRestore,
    Failed,
}

fun interface PlayRestore {
    suspend fun restore(): PlayRestoreOutcome
}
