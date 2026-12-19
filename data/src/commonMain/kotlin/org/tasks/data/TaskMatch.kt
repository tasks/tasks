package org.tasks.data

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import org.tasks.data.entity.Task

data class TaskMatch(
    @Embedded val task: Task,
    @ColumnInfo(name = "match_id") val id: Long,
    @ColumnInfo(name = "match_text") val text: String,
)
