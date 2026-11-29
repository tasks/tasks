package org.tasks.preferences.fragments

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import org.tasks.LocalBroadcastManager
import kotlinx.coroutines.runBlocking
import org.tasks.R
import org.tasks.analytics.AnalyticsEvents
import org.tasks.auth.isUnauthorized
import org.tasks.data.entity.CaldavAccount
import org.tasks.resources.getString
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.sign_in
import org.tasks.preferences.IconPreference
import org.tasks.sync.microsoft.MicrosoftSignInDialogs
import org.tasks.sync.microsoft.MicrosoftSignInViewModel
import org.tasks.themes.TasksSettingsTheme
import org.tasks.themes.Theme
import javax.inject.Inject

@AndroidEntryPoint
class MicrosoftAccount : BaseAccountPreference() {

    @Inject lateinit var localBroadcastManager: LocalBroadcastManager
    @Inject lateinit var theme: Theme

    private val microsoftVM: MicrosoftSignInViewModel by viewModels()

    override fun getPreferenceXml() = R.xml.preferences_google_tasks

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        (view as ViewGroup).addView(
            ComposeView(requireContext()).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    TasksSettingsTheme(
                        theme = theme.themeBase.index,
                        primary = theme.themeColor.primaryColor,
                    ) {
                        MicrosoftSignInDialogs(microsoftVM)
                    }
                }
            }
        )
    }

    override suspend fun setupPreferences(savedInstanceState: Bundle?) {
        super.setupPreferences(savedInstanceState)

        findPreference(R.string.reinitialize_account)
                .setOnPreferenceClickListener { requestLogin() }
    }

    override suspend fun refreshUi(account: CaldavAccount) {
        (findPreference(R.string.sign_in_with_google) as IconPreference).apply {
            if (account.error.isNullOrBlank()) {
                isVisible = false
                return@apply
            }
            isVisible = true
            when {
                account.isUnauthorized() -> {
                    title = runBlocking { getString(Res.string.sign_in) }
                    setSummary(R.string.authentication_required)
                    setOnPreferenceClickListener { requestLogin() }
                }
                else -> {
                    this.title = null
                    this.summary = account.error
                    this.onPreferenceClickListener = null
                }
            }
            iconVisible = true
        }
    }

    private fun requestLogin(): Boolean {
        microsoftVM.signIn(
            requireActivity(),
            username = account.name ?: account.username,
            source = AnalyticsEvents.SOURCE_SIGN_IN_AGAIN,
        )
        return false
    }

    companion object {
        private const val EXTRA_ACCOUNT = "extra_account"

        fun newMicrosoftAccountPreference(account: CaldavAccount) =
                MicrosoftAccount().apply {
                    arguments = Bundle().apply {
                        putParcelable(EXTRA_ACCOUNT, account)
                    }
                }
    }
}