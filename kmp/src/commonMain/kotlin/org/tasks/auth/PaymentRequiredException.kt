package org.tasks.auth

import org.tasks.http.HttpException

class PaymentRequiredException(
    val resume: (suspend (onAuthorized: () -> Unit) -> Unit)? = null,
    cause: Throwable? = null,
) : Exception("Payment required", cause)

suspend fun <T> paymentRequiredOn402(block: suspend () -> T): T =
    try {
        block()
    } catch (e: HttpException) {
        throw if (e.code == 402) PaymentRequiredException(cause = e) else e
    }
