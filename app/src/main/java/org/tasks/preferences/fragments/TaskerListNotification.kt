package org.tasks.preferences.fragments

import android.os.Bundle
import dagger.hilt.android.AndroidEntryPoint
import org.tasks.R
import org.tasks.compose.FilterSelectionActivity.Companion.launch
import org.tasks.compose.FilterSelectionActivity.Companion.registerForFilterPickerResult
import org.tasks.filters.Filter
import org.tasks.filters.MyTasksFilter
import org.tasks.injection.InjectingPreferenceFragment
import org.tasks.locale.bundle.ListNotificationBundle
import org.tasks.preferences.DefaultFilterProvider
import javax.inject.Inject

@AndroidEntryPoint
class TaskerListNotification : InjectingPreferenceFragment() {

    companion object {
        const val EXTRA_FILTER = "extra_filter"

        fun newTaskerListNotification(filter: String?): TaskerListNotification {
            val fragment = TaskerListNotification()
            val args = Bundle()
            args.putString(EXTRA_FILTER, filter)
            fragment.arguments = args
            return fragment
        }
    }

    @Inject lateinit var defaultFilterProvider: DefaultFilterProvider

    // null if the saved filter no longer exists
    var filter: Filter? = null
    var cancelled: Boolean = false
    private val listPickerLauncher = registerForFilterPickerResult {
        filter = it
        refreshPreferences()
    }

    override fun getPreferenceXml() = R.xml.preferences_tasker

    override suspend fun setupPreferences(savedInstanceState: Bundle?) {
        filter = if (savedInstanceState == null) {
            getSavedFilter()
        } else {
            savedInstanceState.getParcelable(EXTRA_FILTER)
        }

        refreshPreferences()

        findPreference(R.string.filter).setOnPreferenceClickListener {
            listPickerLauncher.launch(
                context = requireContext(),
                selectedFilter = filter,
            )
            false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putParcelable(EXTRA_FILTER, filter)
    }

    private suspend fun getSavedFilter(): Filter? =
        when (val preferenceValue = arguments?.getString(EXTRA_FILTER)) {
            null -> MyTasksFilter.create()
            else -> defaultFilterProvider.getFilterFromPreference(preferenceValue, null)
        }

    private fun refreshPreferences() {
        findPreference(R.string.filter).summary = filter?.title ?: getString(R.string.none)
    }

    fun getResultBlurb(): String? = filter?.title

    fun getBundle(): Bundle? = filter?.let {
        ListNotificationBundle.generateBundle(defaultFilterProvider.getFilterPreferenceValue(it))
    }
}