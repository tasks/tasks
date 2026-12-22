package org.tasks.preferences.fragments

import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.fragment.compose.content
import com.todoroo.andlib.utility.AndroidUtilities.atLeastOreoMR1
import com.todoroo.astrid.activity.BeastModePreferences
import dagger.hilt.android.AndroidEntryPoint
import org.tasks.compose.settings.TaskEditScreen
import org.tasks.themes.Theme
import javax.inject.Inject

@AndroidEntryPoint
class TaskEditPreferences : Fragment() {

    @Inject lateinit var theme: Theme

    private val viewModel: TaskEditPreferencesViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: android.os.Bundle?
    ) = content {
        SettingsTheme(theme) {
            TaskEditScreen(
                showWithoutUnlockVisible = atLeastOreoMR1(),
                showLinks = viewModel.showLinks,
                backButtonSaves = viewModel.backButtonSaves,
                multilineTitle = viewModel.multilineTitle,
                showComments = viewModel.showComments,
                showWithoutUnlock = viewModel.showWithoutUnlock,
                onCustomizeEditScreen = {
                    startActivity(
                        Intent(requireContext(), BeastModePreferences::class.java)
                    )
                },
                onShowLinks = { viewModel.updateShowLinks(it) },
                onBackButtonSaves = { viewModel.updateBackButtonSaves(it) },
                onMultilineTitle = { viewModel.updateMultilineTitle(it) },
                onShowComments = { viewModel.updateShowComments(it) },
                onShowWithoutUnlock = { viewModel.updateShowWithoutUnlock(it) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshState()
    }
}
