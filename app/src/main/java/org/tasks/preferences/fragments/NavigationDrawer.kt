package org.tasks.preferences.fragments

import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.fragment.compose.content
import dagger.hilt.android.AndroidEntryPoint
import org.tasks.activities.NavigationDrawerCustomization
import org.tasks.compose.settings.NavigationDrawerContent
import org.tasks.themes.Theme
import javax.inject.Inject

@AndroidEntryPoint
class NavigationDrawer : Fragment() {

    @Inject lateinit var theme: Theme

    private val viewModel: NavigationDrawerHiltViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: android.os.Bundle?
    ) = content {
        SettingsTheme(theme) {
            NavigationDrawerContent(
                viewModel = viewModel,
                onCustomizeDrawer = {
                    startActivity(
                        Intent(requireContext(), NavigationDrawerCustomization::class.java)
                    )
                },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshState()
    }
}
