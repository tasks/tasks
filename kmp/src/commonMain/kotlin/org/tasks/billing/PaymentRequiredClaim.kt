package org.tasks.billing

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException

sealed interface PaymentRequiredOutcome {
    data object Claimed : PaymentRequiredOutcome

    data class InUse(val existingAccount: String) : PaymentRequiredOutcome

    data object NotClaimed : PaymentRequiredOutcome
}

fun interface PaymentRequiredClaim {
    suspend fun claimForPaymentRequired(): PaymentRequiredOutcome
}

class PaymentRequiredClaims(
    private val claims: () -> List<PaymentRequiredClaim>,
) : PaymentRequiredClaim {
    override suspend fun claimForPaymentRequired(): PaymentRequiredOutcome {
        var outcome: PaymentRequiredOutcome = PaymentRequiredOutcome.NotClaimed
        for (claim in claims()) {
            val result = try {
                claim.claimForPaymentRequired()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "Failed to claim the held subscription" }
                PaymentRequiredOutcome.NotClaimed
            }
            when (result) {
                PaymentRequiredOutcome.Claimed -> return result
                is PaymentRequiredOutcome.InUse -> outcome = result
                PaymentRequiredOutcome.NotClaimed -> {}
            }
        }
        return outcome
    }

    companion object {
        private const val TAG = "PaymentRequiredClaims"
    }
}
