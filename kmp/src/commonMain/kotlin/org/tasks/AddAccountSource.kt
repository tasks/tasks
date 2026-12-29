package org.tasks

import androidx.navigation3.runtime.NavKey

internal val List<NavKey>.addAccountSource: String
    get() = if (any { it is WelcomeDestination }) "onboarding" else "settings"
