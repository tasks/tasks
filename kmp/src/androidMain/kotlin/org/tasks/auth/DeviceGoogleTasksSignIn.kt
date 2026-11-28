package org.tasks.auth

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.tasks.analytics.Analytics
import org.tasks.data.dao.CaldavDao
import org.tasks.gtasks.GoogleAccountManager
import org.tasks.gtasks.GoogleAccountPicker
import org.tasks.ui.DisplayableException
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.cannot_access_account

class DeviceGoogleTasksSignIn(
    private val googleAccountPicker: GoogleAccountPicker,
    private val caldavDao: CaldavDao,
    private val analytics: Analytics,
    private val authorizedOnAccountChosen: Boolean = false,
) : PlatformSignIn {

    override suspend fun signIn(loginHint: String?, onAuthorized: () -> Unit) {
        val accountName = if (authorizedOnAccountChosen) {
            googleAccountPicker.pick(loginHint, onAccountChosen = onAuthorized)
        } else {
            googleAccountPicker.pick(loginHint).also { onAuthorized() }
        }
        withContext(NonCancellable) {
            setupGoogleTasksAccount(accountName, caldavDao, analytics)
        }
    }
}

class CannotAccessAccountSignIn(private val delegate: PlatformSignIn) : PlatformSignIn {
    override suspend fun signIn(loginHint: String?, onAuthorized: () -> Unit) {
        try {
            delegate.signIn(loginHint, onAuthorized)
        } catch (e: GoogleAccountManager.AccountNotFoundException) {
            throw DisplayableException(Res.string.cannot_access_account)
        }
    }
}
