package org.tasks.billing

import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingResult
import org.junit.Assert.assertEquals
import org.junit.Test
import org.tasks.billing.PlayBillingClient.Companion.responseCodeString

class ResponseCodeStringTest {
    private fun code(responseCode: Int) =
        BillingResult.newBuilder().setResponseCode(responseCode).build().responseCodeString

    @Test
    fun networkErrorIsNamed() {
        assertEquals("NETWORK_ERROR", code(BillingResponseCode.NETWORK_ERROR))
    }

    @Test
    fun unmappedCodeKeepsTheNumber() {
        assertEquals("UNKNOWN_99", code(99))
    }
}
