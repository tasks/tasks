package org.tasks.auth

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.tasks.R
import org.tasks.analytics.AnalyticsEvents
import org.tasks.billing.Inventory
import org.tasks.billing.PurchaseActivity
import org.tasks.billing.PurchaseActivity.Companion.EXTRA_NAME_YOUR_PRICE
import org.tasks.compose.SignInProvider
import org.tasks.compose.SignInProviderDialog
import org.tasks.compose.accounts.SignInErrorDialog
import org.tasks.compose.accounts.SignInOutcome
import org.tasks.compose.accounts.SignInProgressDialog
import org.tasks.compose.accounts.SignInState
import org.tasks.data.dao.CaldavDao
import org.tasks.extensions.Context.openUri
import org.tasks.themes.TasksTheme
import org.tasks.themes.Theme
import javax.inject.Inject

@AndroidEntryPoint
class SignInActivity : ComponentActivity() {
    @Inject lateinit var theme: Theme

    @Inject lateinit var inventory: Inventory

    @Inject lateinit var caldavDao: CaldavDao

    private val viewModel: SignInViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    when (state) {
                        is SignInState.Finished -> {
                            finish(state.outcome)
                        }

                        is SignInState.Error.Failed -> {
                            returnError(state.message)
                            finish()
                        }

                        SignInState.Error.PaymentRequired,
                        SignInState.Error.UpgradeRequired,
                        -> {
                            startPurchase()
                        }

                        else -> {}
                    }
                }
            }
        }

        lifecycleScope.launch {
            val target = resolveSignIn(requestedProvider())
            val autoSelect = target.provider
            if (autoSelect != null) {
                setContent {
                    TasksTheme(
                        theme = theme.themeBase.index,
                        primary = theme.themeColor.primaryColor,
                    ) {
                        SignInDialogs()
                    }
                }
                viewModel.signIn(autoSelect, target.loginHint, source())
            } else {
                setContent {
                    TasksTheme(
                        theme = theme.themeBase.index,
                        primary = theme.themeColor.primaryColor,
                    ) {
                        SignInDialogs()
                        val idle = viewModel.state.collectAsStateWithLifecycle().value == SignInState.Idle
                        if (idle && viewModel.provider == null) {
                            Dialog(onDismissRequest = { finish() }) {
                                SignInProviderDialog(
                                    onSelected = { provider ->
                                        viewModel.signIn(provider.oauthProvider, loginHint = null, source())
                                    },
                                    onHelp = {
                                        openUri(R.string.help_url_sync)
                                        finish()
                                    },
                                    onCancel = { finish() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun resolveSignIn(provider: OAuthProvider?): TasksOrgSignIn =
        caldavDao.resolveTasksOrgSignIn(
            provider = provider,
            account = intent.getStringExtra(EXTRA_ACCOUNT)?.let { caldavDao.getAccountByUuid(it) },
        )

    private fun retry(provider: OAuthProvider) {
        lifecycleScope.launch {
            val target = resolveSignIn(provider)
            viewModel.retry(target.provider ?: provider, target.loginHint, source())
        }
    }

    private fun source(): String = intent.getStringExtra(EXTRA_SOURCE) ?: AnalyticsEvents.SOURCE_ADD_ACCOUNT

    private fun requestedProvider(): OAuthProvider? =
        intent
            .getStringExtra(EXTRA_PROVIDER)
            ?.let { name -> SignInProvider.entries.firstOrNull { it.name == name } }
            ?.oauthProvider

    @Composable
    private fun SignInDialogs() {
        val state = viewModel.state.collectAsStateWithLifecycle().value
        SignInProgressDialog(
            signInState = state,
            onCancel = {
                if (viewModel.cancel()) {
                    setResult(RESULT_CANCELED)
                    finish()
                }
            },
        )
        when (state) {
            is SignInState.Error.AccountInUse,
            is SignInState.Error.DifferentAccount,
            -> {
                SignInErrorDialog(
                    signInState = state,
                    onDismiss = { finish() },
                    onRetry = { (state as? SignInState.Error.DifferentAccount)?.let { retry(it.provider) } },
                    onPaymentRequired = null,
                )
            }

            else -> {}
        }
    }

    private fun startPurchase() {
        startActivityForResult(
            Intent(this, PurchaseActivity::class.java)
                .putExtra(EXTRA_NAME_YOUR_PRICE, false)
                .putExtra(PurchaseActivity.EXTRA_SOURCE, PAYWALL_SOURCE),
            RC_PURCHASE,
        )
        viewModel.purchaseStarted()
    }

    private fun finish(outcome: SignInOutcome) {
        when (outcome) {
            SignInOutcome.CREATED -> {
                setResult(RESULT_OK)
            }

            SignInOutcome.CANCELLED -> {
                returnError(getString(R.string.authorization_cancelled))
            }

            SignInOutcome.SUPERSEDED -> {}
        }
        finish()
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        if (requestCode != RC_PURCHASE) {
            super.onActivityResult(requestCode, resultCode, data)
            return
        }
        if (inventory.subscription.value?.isTasksSubscription != true) {
            finish()
            return
        }
        viewModel.retryAfterPurchase()
    }

    private fun returnError(message: String?) {
        setResult(RESULT_CANCELED, Intent().putExtra(EXTRA_ERROR, message))
    }

    companion object {
        const val EXTRA_ERROR = "extra_error"
        const val EXTRA_PROVIDER = "extra_provider"
        const val EXTRA_ACCOUNT = "extra_account"
        const val EXTRA_SOURCE = "extra_source"
        private const val RC_PURCHASE = 101
        private const val PAYWALL_SOURCE = "sign_in"
    }
}
