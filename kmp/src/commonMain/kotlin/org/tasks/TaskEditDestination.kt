package org.tasks

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import org.tasks.data.UUIDHelper
import org.tasks.filters.CaldavFilter
import org.tasks.filters.Filter
import org.tasks.filters.TagFilter

@Serializable
data class TaskEditDestination(
    val taskId: Long,
    val remoteId: String,
    val listId: Long? = null,
    val tagUuid: String? = null,
    val isSubtaskDraft: Boolean = false,
    val inheritParentStatus: Boolean = false,
) : NavKey

fun newTaskDestination(filter: Filter?): TaskEditDestination =
    TaskEditDestination(
        taskId = 0L,
        remoteId = UUIDHelper.newUUID(),
        listId = (filter as? CaldavFilter)?.calendar?.id,
        tagUuid = (filter as? TagFilter)?.uuid,
    )
