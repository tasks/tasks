package org.tasks.compose.home

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity.RESULT_OK
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat.getParcelableExtra
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_FILTER
import com.todoroo.astrid.activity.MainActivityViewModel
import kotlinx.coroutines.launch
import org.tasks.activities.TagSettingsActivity
import org.tasks.compose.drawer.DrawerItem
import org.tasks.filters.Filter
import org.tasks.filters.FilterProvider
import org.tasks.filters.FilterProvider.Companion.REQUEST_NEW_LIST
import org.tasks.filters.FilterProvider.Companion.REQUEST_NEW_PLACE
import org.tasks.filters.FilterProvider.Companion.REQUEST_NEW_TAGS
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.location.LocationPickerActivity
import timber.log.Timber

@Composable
fun rememberDrawerAddHandler(
    viewModel: MainActivityViewModel,
    showNewFilterDialog: () -> Unit,
    beforeAdd: suspend () -> Unit = {},
): (DrawerItem.Header) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentShowNewFilterDialog by rememberUpdatedState(showNewFilterDialog)
    val currentBeforeAdd by rememberUpdatedState(beforeAdd)
    val newList =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data
                    ?.let { getParcelableExtra(it, OPEN_FILTER, Filter::class.java) }
                    ?.let { viewModel.setFilter(it) }
            }
        }
    val createList = rememberNewListHandler(viewModel) { filter ->
        filter?.let { viewModel.setFilter(it) }
    }

    return { item ->
        scope.launch {
            currentBeforeAdd()
            when (item.header.addIntentRc) {
                FilterProvider.REQUEST_NEW_FILTER ->
                    currentShowNewFilterDialog()

                REQUEST_NEW_PLACE ->
                    newList.launch(Intent(context, LocationPickerActivity::class.java))

                REQUEST_NEW_TAGS ->
                    newList.launch(Intent(context, TagSettingsActivity::class.java))

                REQUEST_NEW_LIST ->
                    when (item.header.subheaderType) {
                        NavigationDrawerSubheader.SubheaderType.TASKS,
                        NavigationDrawerSubheader.SubheaderType.CALDAV ->
                            viewModel.getAccount(item.header.id.toLong())?.let(createList)

                        else -> {}
                    }

                else -> Timber.e("Unhandled request code: $item")
            }
        }
    }
}
