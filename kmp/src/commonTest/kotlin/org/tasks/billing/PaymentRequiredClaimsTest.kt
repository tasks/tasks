package org.tasks.billing

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PaymentRequiredClaimsTest {
    @Test
    fun aStoreThatThrowsDoesNotHideTheNextStoresReceipt() = runTest {
        val claims = PaymentRequiredClaims {
            listOf(
                PaymentRequiredClaim { throw IllegalStateException("storage unreadable") },
                PaymentRequiredClaim { PaymentRequiredOutcome.Claimed },
            )
        }

        assertEquals(PaymentRequiredOutcome.Claimed, claims.claimForPaymentRequired())
    }

    @Test
    fun aClaimBeatsAnotherStoresSubscriptionFundingSomeoneElse() = runTest {
        val claims = PaymentRequiredClaims {
            listOf(
                PaymentRequiredClaim { PaymentRequiredOutcome.InUse("b**@e**.com") },
                PaymentRequiredClaim { PaymentRequiredOutcome.Claimed },
            )
        }

        assertEquals(PaymentRequiredOutcome.Claimed, claims.claimForPaymentRequired())
    }

    @Test
    fun aSubscriptionFundingSomeoneElseIsNamedWhenNothingClaims() = runTest {
        val claims = PaymentRequiredClaims {
            listOf(
                PaymentRequiredClaim { PaymentRequiredOutcome.NotClaimed },
                PaymentRequiredClaim { PaymentRequiredOutcome.InUse("b**@e**.com") },
            )
        }

        assertEquals(PaymentRequiredOutcome.InUse("b**@e**.com"), claims.claimForPaymentRequired())
    }
}
