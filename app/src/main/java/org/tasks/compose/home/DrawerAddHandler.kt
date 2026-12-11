package org.tasks.compose.home

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity.RESULT_OK
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat.getParcelableExtra
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_FILTER
import com.todoroo.astrid.activity.MainActivityViewModel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource as composeStringResource
import org.tasks.R
import org.tasks.activities.TagSettingsActivity
import org.tasks.billing.PurchaseActivity
import org.tasks.billing.PurchaseActivity.Companion.EXTRA_NAME_YOUR_PRICE
import org.tasks.billing.PurchaseActivity.Companion.EXTRA_SOURCE
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_ACCOUNT
import org.tasks.caldav.LocalListSettingsActivity
import org.tasks.compose.drawer.DrawerItem
import org.tasks.data.OpenTaskApp
import org.tasks.data.listSettingsClass
import org.tasks.filters.Filter
import org.tasks.filters.FilterProvider
import org.tasks.filters.FilterProvider.Companion.REQUEST_NEW_LIST
import org.tasks.filters.FilterProvider.Companion.REQUEST_NEW_PLACE
import org.tasks.filters.FilterProvider.Companion.REQUEST_NEW_TAGS
import org.tasks.filters.NavigationDrawerSubheader
import org.tasks.location.LocationPickerActivity
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.upgrade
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
    val openTaskAppDialog = remember { mutableStateOf<OpenTaskApp?>(null) }
    val guestDialog = remember { mutableStateOf(false) }
    val guestAccountId = rememberSaveable { mutableStateOf<Long?>(null) }
    val guestPurchase =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val accountId = guestAccountId.value
            guestAccountId.value = null
            if (result.resultCode != RESULT_OK || accountId == null) {
                return@rememberLauncherForActivityResult
            }
            scope.launch {
                if (viewModel.refreshTasksGuest() != false) return@launch
                val account = viewModel.getAccount(accountId) ?: return@launch
                newList.launch(
                    Intent(context, account.listSettingsClass())
                        .putExtra(EXTRA_CALDAV_ACCOUNT, account)
                )
            }
        }

    openTaskAppDialog.value?.let { app ->
        AlertDialog(
            onDismissRequest = { openTaskAppDialog.value = null },
            text = {
                Text(
                    text = "To create new lists, open ${app.name} and add them there.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            dismissButton = {
                TextButton(onClick = { openTaskAppDialog.value = null }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    openTaskAppDialog.value = null
                    context.packageManager
                        .getLaunchIntentForPackage(app.packageName)
                        ?.let { context.startActivity(it) }
                }) {
                    Text("Open ${app.name}")
                }
            },
        )
    }

    if (guestDialog.value) {
        AlertDialog(
            onDismissRequest = {
                guestDialog.value = false
                guestAccountId.value = null
            },
            title = { Text(composeStringResource(Res.string.upgrade)) },
            text = { Text(stringResource(R.string.guest_create_list_message)) },
            dismissButton = {
                TextButton(onClick = {
                    guestDialog.value = false
                    guestAccountId.value = null
                    scope.launch {
                        val account = viewModel.getOrCreateLocalAccount()
                        newList.launch(
                            Intent(context, LocalListSettingsActivity::class.java)
                                .putExtra(EXTRA_CALDAV_ACCOUNT, account)
                        )
                    }
                }) { Text(stringResource(R.string.local_lists)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    guestDialog.value = false
                    guestPurchase.launch(
                        Intent(context, PurchaseActivity::class.java)
                            .putExtra(EXTRA_SOURCE, "guest_create_list")
                            .putExtra(EXTRA_NAME_YOUR_PRICE, false)
                    )
                }) { Text(composeStringResource(Res.string.upgrade)) }
            },
        )
    }

    return { item ->
        if (item.openTaskApp != null) {
            openTaskAppDialog.value = item.openTaskApp
        } else {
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
                            NavigationDrawerSubheader.SubheaderType.TASKS -> {
                                val account = viewModel.getAccount(item.header.id.toLong())
                                if (account != null && viewModel.isTasksGuest()) {
                                    guestAccountId.value = account.id
                                    guestDialog.value = true
                                } else if (account != null) {
                                    newList.launch(
                                        Intent(context, account.listSettingsClass())
                                            .putExtra(EXTRA_CALDAV_ACCOUNT, account)
                                    )
                                }
                            }

                            NavigationDrawerSubheader.SubheaderType.CALDAV ->
                                viewModel
                                    .getAccount(item.header.id.toLong())
                                    ?.let {
                                        newList.launch(
                                            Intent(context, it.listSettingsClass())
                                                .putExtra(EXTRA_CALDAV_ACCOUNT, it)
                                        )
                                    }

                            else -> {}
                        }

                    else -> Timber.e("Unhandled request code: $item")
                }
            }
        }
    }
}
