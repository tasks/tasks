package org.tasks.billing

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.tasks.auth.HeldPurchaseClaim
import org.tasks.caldav.CaldavClientFactory
import org.tasks.caldav.TasksAccountClient
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.caldav.TasksAccountResponse
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.tasksAccount
import org.tasks.data.entity.CaldavAccount

sealed interface ClaimOutcome {
    data object Claimed : ClaimOutcome

    data class InUse(val existingAccount: String) : ClaimOutcome

    data object Unauthorized : ClaimOutcome

    data object Other : ClaimOutcome
}

data class ClaimReceipt(
    val token: String,
    val covers: Boolean,
    val cloud: Boolean,
)

class TasksAccountClaimer<R : Any>(
    tag: String,
    private val provider: String,
    private val caldavDao: CaldavDao,
    private val clientFactory: CaldavClientFactory?,
    private val accountData: TasksAccountDataRepository?,
    private val alreadyHeld: (TasksAccountResponse) -> Boolean,
    private val send: suspend (TasksAccountClient, String) -> R,
    private val failed: R,
    private val outcome: (R) -> ClaimOutcome,
) {
    private val logger = Logger.withTag(tag)
    private val claims = Mutex()

    suspend fun claim(receipt: ClaimReceipt): R? {
        val account = tasksAccount() ?: return null
        if (currentAccount()?.let { coveredElsewhere(it) } == true) {
            logger.i { "The account is covered by another subscription, not claiming" }
            return null
        }
        val result = post(receipt) ?: return null
        val outcome = outcome(result)
        if (outcome is ClaimOutcome.InUse && receipt.covers) {
            try {
                caldavDao.setError(
                    account.id,
                    "${CaldavAccount.ERROR_PURCHASE_TOKEN_IN_USE}${outcome.existingAccount}",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Failed to record the claim on the account" }
            }
        }
        return result
    }

    suspend fun claimIfMissing(receipt: ClaimReceipt): R? {
        if (tasksAccount() == null) {
            return null
        }
        val account = currentAccount()
        if (account != null && (alreadyHeld(account) || coveredElsewhere(account))) {
            return null
        }
        return post(receipt)
    }

    suspend fun claimHeld(username: String, token: String, receipt: ClaimReceipt): HeldPurchaseClaim {
        val factory = clientFactory ?: return HeldPurchaseClaim.NotClaimed
        if (!receipt.cloud) {
            return HeldPurchaseClaim.NotClaimed
        }
        val result = try {
            claims.withLock {
                factory.forTasksCredentials(username, token).use { send(it, receipt.token) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(e) { "Failed to claim the purchase at sign-in" }
            return HeldPurchaseClaim.NotClaimed
        }
        return when (val outcome = outcome(result)) {
            ClaimOutcome.Claimed -> {
                logger.i { "Claimed at sign-in" }
                HeldPurchaseClaim.Claimed
            }
            is ClaimOutcome.InUse -> if (receipt.covers) {
                logger.i { "The subscription held here funds ${outcome.existingAccount}" }
                HeldPurchaseClaim.CoveringAnotherAccount(outcome.existingAccount)
            } else {
                logger.i {
                    "A receipt that covers nothing funds ${outcome.existingAccount}, " +
                        "signing in without it"
                }
                HeldPurchaseClaim.NotClaimed
            }
            else -> {
                logger.w { "Not claimed at sign-in: $result" }
                HeldPurchaseClaim.NotClaimed
            }
        }
    }

    suspend fun claimForPaymentRequired(receipt: ClaimReceipt): PaymentRequiredOutcome {
        if (!receipt.covers || !receipt.cloud) {
            return PaymentRequiredOutcome.NotClaimed
        }
        logger.i { "Payment required while holding a cloud subscription, claiming it again" }
        val result = post(receipt) ?: return PaymentRequiredOutcome.NotClaimed
        return when (val outcome = outcome(result)) {
            ClaimOutcome.Claimed -> PaymentRequiredOutcome.Claimed
            is ClaimOutcome.InUse -> PaymentRequiredOutcome.InUse(outcome.existingAccount)
            ClaimOutcome.Unauthorized, ClaimOutcome.Other -> PaymentRequiredOutcome.NotClaimed
        }
    }

    fun watch(scope: CoroutineScope, receipt: suspend () -> ClaimReceipt?) {
        scope.launch {
            try {
                caldavDao.watchAccounts()
                    .map { accounts -> accounts.firstOrNull { it.isTasksOrg }?.uuid }
                    .distinctUntilChanged()
                    .filterNotNull()
                    .collect {
                        try {
                            receipt()?.let { claimIfMissing(it) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            logger.e(e) { "Failed to claim for the Tasks.org account" }
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Stopped watching the Tasks.org account" }
            }
        }
    }

    private suspend fun currentAccount(): TasksAccountResponse? = try {
        accountData?.getAccountResponse()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.e(e) { "Failed to read the account" }
        null
    }

    private fun coveredElsewhere(account: TasksAccountResponse) =
        account.subscriptions.any { it.provider != provider }

    private suspend fun post(receipt: ClaimReceipt): R? {
        if (!receipt.cloud) {
            return null
        }
        val factory = clientFactory ?: return null
        val account = tasksAccount() ?: return null
        val result = claims.withLock {
            val result = try {
                factory.forTasksAccount(account).use { send(it, receipt.token) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Failed to claim the purchase" }
                failed
            }
            logger.i { "Claim: $result" }
            try {
                if (outcome(result) == ClaimOutcome.Unauthorized) {
                    caldavDao.setError(account.id, CaldavAccount.ERROR_UNAUTHORIZED)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Failed to record the claim on the account" }
            }
            result
        }
        if (outcome(result) == ClaimOutcome.Claimed) {
            try {
                accountData?.fetchAndCache(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.e(e) { "Failed to refresh the account after claiming" }
            }
        }
        return result
    }

    private suspend fun tasksAccount(): CaldavAccount? = try {
        caldavDao.tasksAccount()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.e(e) { "Failed to read the Tasks.org account" }
        null
    }
}
