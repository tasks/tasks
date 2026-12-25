package org.tasks

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.tasks.compose.pricing.PricingMode

class PaywallRequestsTest {
    private val requests = PaywallRequests()

    @Test
    fun aPaywallRequestOpensPricingForItsSource() = runBlocking {
        requests.open(source = "themes")

        assertEquals("themes", requests.openRequests.first().source)
    }

    @Test
    fun aCloudOnlyRequestOpensTheCloudPaywall() = runBlocking {
        requests.open(source = "banner", cloudOnly = true)

        assertEquals(PricingMode.CLOUD_ONLY, requests.openRequests.first().mode)
    }

    @Test
    fun aRequestMadeBeforeTheAppListensIsStillDelivered() = runBlocking {
        requests.open(source = "nag")
        requests.open(source = "colors")

        assertEquals("nag", requests.openRequests.first().source)
        assertEquals("colors", requests.openRequests.first().source)
    }

    @Test
    fun completingARequestedPaywallIsReported() = runBlocking {
        requests.open(source = "themes")

        requests.complete(requests.openRequests.first())

        assertEquals(Unit, withTimeout(1_000) { requests.completed.first() })
    }

    @Test
    fun completingAPaywallTheAppOpenedItselfIsNotReported() = runBlocking {
        requests.complete(PricingDestination(source = "drawer"))

        assertNull(withTimeoutOrNull(100) { requests.completed.first() })
    }

    @Test
    fun aRequestedPaywallIsStillReportedAfterTheProcessIsRestored() = runBlocking {
        requests.open(source = "nag")
        val restored = requests.openRequests.first()

        PaywallRequests().run {
            complete(restored)
            assertEquals(Unit, withTimeout(1_000) { completed.first() })
        }
    }
}
