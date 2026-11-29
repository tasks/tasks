package org.tasks.auth

class ProviderSignInException(
    val report: String,
    val expected: Boolean,
    cause: Throwable,
) : Exception(cause.message, cause)
