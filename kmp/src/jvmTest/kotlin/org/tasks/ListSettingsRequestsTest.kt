package org.tasks

import androidx.compose.runtime.saveable.SaverScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListSettingsRequestsTest {
    private val requests = ListSettingsRequests()
    private val scope = SaverScope { true }

    private fun roundTrip(request: ListSettingsRequest?): ListSettingsRequest? =
        with(ListSettingsRequestSaver) { scope.save(request)?.let { restore(it) } }

    @Test
    fun aRequestSentBeforeAnyoneListensIsDelivered() = runBlocking {
        requests.open(ListSettingsRequest.EditList(4))

        assertEquals(ListSettingsRequest.EditList(4), requests.openRequests.first())
    }

    @Test
    fun requestsAreDeliveredInOrder() = runBlocking {
        requests.open(ListSettingsRequest.EditTag("tag"))
        requests.open(ListSettingsRequest.NewTag)

        assertEquals(
            listOf(ListSettingsRequest.EditTag("tag"), ListSettingsRequest.NewTag),
            requests.openRequests.take(2).toList(),
        )
    }

    @Test
    fun editingAListSurvivesSaving() {
        assertEquals(ListSettingsRequest.EditList(12), roundTrip(ListSettingsRequest.EditList(12)))
    }

    @Test
    fun editingATagSurvivesSaving() {
        assertEquals(ListSettingsRequest.EditTag("a:b"), roundTrip(ListSettingsRequest.EditTag("a:b")))
    }

    @Test
    fun creatingAListSurvivesSaving() {
        assertEquals(ListSettingsRequest.NewList(3), roundTrip(ListSettingsRequest.NewList(3)))
    }

    @Test
    fun creatingATagSurvivesSaving() {
        assertEquals(ListSettingsRequest.NewTag, roundTrip(ListSettingsRequest.NewTag))
    }

    @Test
    fun noRequestSavesNothing() {
        assertNull(with(ListSettingsRequestSaver) { scope.save(null) })
    }
}
