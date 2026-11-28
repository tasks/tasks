package org.tasks.sync.microsoft

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.tasks.auth.signInError
import org.tasks.extensions.Context.toast
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class MicrosoftSignInViewModel @Inject constructor(
    private val microsoftSignIn: MicrosoftSignIn,
) : ViewModel() {
    private var signIn: Job? = null

    fun signIn(activity: Activity, username: String? = null) {
        if (signIn?.isActive == true) {
            return
        }
        val context = activity.applicationContext
        val platformSignIn = microsoftSignIn.from(activity)
        signIn = viewModelScope.launch {
            try {
                platformSignIn.signIn(username) {}
                Timber.d("Successfully signed in")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e)
                context.toast(e.signInError())
            }
        }
    }
}
