package org.tasks.auth

import kotlinx.coroutines.CancellationException

class RedirectSupersededException : CancellationException("Another sign-in was started")
