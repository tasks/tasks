package org.tasks.sync.microsoft

import android.app.Activity
import org.tasks.auth.PlatformSignIn

fun interface MicrosoftSignIn {
    fun from(activity: suspend () -> Activity?): PlatformSignIn
}
