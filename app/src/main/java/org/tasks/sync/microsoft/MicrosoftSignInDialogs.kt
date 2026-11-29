package org.tasks.sync.microsoft

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tasks.compose.accounts.SignInErrorDialog
import org.tasks.compose.accounts.SignInProgressDialog

@Composable
fun MicrosoftSignInDialogs(viewModel: MicrosoftSignInViewModel) {
    SignInProgressDialog(viewModel.session)
    SignInErrorDialog(
        signInState = viewModel.state.collectAsStateWithLifecycle().value,
        onDismiss = viewModel::dismissError,
        onRetry = null,
        onPaymentRequired = null,
    )
}
