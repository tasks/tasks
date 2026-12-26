package org.tasks

import androidx.compose.runtime.saveable.Saver
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

sealed interface ListSettingsRequest {
    data class EditList(val calendarId: Long) : ListSettingsRequest
    data class EditTag(val uuid: String) : ListSettingsRequest
    data class NewList(val accountId: Long) : ListSettingsRequest
    data object NewTag : ListSettingsRequest
}

class ListSettingsRequests {
    private val requests = Channel<ListSettingsRequest>(Channel.BUFFERED)
    val openRequests: Flow<ListSettingsRequest> = requests.receiveAsFlow()

    fun open(request: ListSettingsRequest) {
        requests.trySend(request)
    }
}

val ListSettingsRequestSaver = Saver<ListSettingsRequest?, String>(
    save = { request ->
        when (request) {
            null -> null
            is ListSettingsRequest.EditList -> "list:${request.calendarId}"
            is ListSettingsRequest.EditTag -> "tag:${request.uuid}"
            is ListSettingsRequest.NewList -> "new_list:${request.accountId}"
            ListSettingsRequest.NewTag -> "new_tag"
        }
    },
    restore = { saved ->
        val value = saved.substringAfter(':')
        when (saved.substringBefore(':')) {
            "list" -> value.toLongOrNull()?.let { ListSettingsRequest.EditList(it) }
            "tag" -> ListSettingsRequest.EditTag(value)
            "new_list" -> value.toLongOrNull()?.let { ListSettingsRequest.NewList(it) }
            "new_tag" -> ListSettingsRequest.NewTag
            else -> null
        }
    },
)
