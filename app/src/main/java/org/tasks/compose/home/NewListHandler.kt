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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.IntentCompat.getParcelableExtra
import com.todoroo.astrid.activity.MainActivity.Companion.OPEN_FILTER
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource as composeStringResource
import org.tasks.R
import org.tasks.billing.PurchaseActivity
import org.tasks.billing.PurchaseActivity.Companion.EXTRA_NAME_YOUR_PRICE
import org.tasks.billing.PurchaseActivity.Companion.EXTRA_SOURCE
import org.tasks.caldav.BaseCaldavCalendarSettingsActivity.Companion.EXTRA_CALDAV_ACCOUNT
import org.tasks.caldav.LocalListSettingsActivity
import org.tasks.data.OpenTaskApp
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.TYPE_OPENTASKS
import org.tasks.data.listSettingsClass
import org.tasks.data.openTaskApp
import org.tasks.filters.Filter
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.upgrade

interface NewListAccounts {
    suspend fun getAccount(id: Long): CaldavAccount?
    suspend fun isTasksGuest(): Boolean
    suspend fun refreshTasksGuest(): Boolean?
    suspend fun getOrCreateLocalAccount(): CaldavAccount
}

@Composable
fun rememberNewListHandler(
    accounts: NewListAccounts,
    onResult: (Filter?) -> Unit,
): (CaldavAccount) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnResult by rememberUpdatedState(onResult)
    val newList =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            currentOnResult(
                result.data
                    ?.takeIf { result.resultCode == RESULT_OK }
                    ?.let { getParcelableExtra(it, OPEN_FILTER, Filter::class.java) }
            )
        }
    fun launchListSettings(account: CaldavAccount) {
        newList.launch(
            Intent(context, account.listSettingsClass())
                .putExtra(EXTRA_CALDAV_ACCOUNT, account)
        )
    }
    var openTaskApp by rememberSaveable(stateSaver = OpenTaskAppSaver) {
        mutableStateOf<OpenTaskApp?>(null)
    }
    var guestAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showGuestDialog by rememberSaveable { mutableStateOf(false) }
    val guestPurchase =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val accountId = guestAccountId
            guestAccountId = null
            if (result.resultCode != RESULT_OK || accountId == null) {
                currentOnResult(null)
                return@rememberLauncherForActivityResult
            }
            scope.launch {
                val account = accounts
                    .takeIf { it.refreshTasksGuest() == false }
                    ?.getAccount(accountId)
                if (account == null) {
                    currentOnResult(null)
                } else {
                    launchListSettings(account)
                }
            }
        }

    openTaskApp?.let { app ->
        AlertDialog(
            onDismissRequest = {
                openTaskApp = null
                currentOnResult(null)
            },
            text = {
                Text(
                    text = "To create new lists, open ${app.name} and add them there.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    openTaskApp = null
                    currentOnResult(null)
                }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    openTaskApp = null
                    context.packageManager
                        .getLaunchIntentForPackage(app.packageName)
                        ?.let { context.startActivity(it) }
                    currentOnResult(null)
                }) {
                    Text("Open ${app.name}")
                }
            },
        )
    }

    if (showGuestDialog) {
        AlertDialog(
            onDismissRequest = {
                showGuestDialog = false
                guestAccountId = null
                currentOnResult(null)
            },
            title = { Text(composeStringResource(Res.string.upgrade)) },
            text = { Text(stringResource(R.string.guest_create_list_message)) },
            dismissButton = {
                TextButton(onClick = {
                    showGuestDialog = false
                    guestAccountId = null
                    scope.launch {
                        val account = accounts.getOrCreateLocalAccount()
                        newList.launch(
                            Intent(context, LocalListSettingsActivity::class.java)
                                .putExtra(EXTRA_CALDAV_ACCOUNT, account)
                        )
                    }
                }) { Text(stringResource(R.string.local_lists)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    showGuestDialog = false
                    guestPurchase.launch(
                        Intent(context, PurchaseActivity::class.java)
                            .putExtra(EXTRA_SOURCE, "guest_create_list")
                            .putExtra(EXTRA_NAME_YOUR_PRICE, false)
                    )
                }) { Text(composeStringResource(Res.string.upgrade)) }
            },
        )
    }

    return { account ->
        val app = account.takeIf { it.accountType == TYPE_OPENTASKS }?.openTaskApp
        if (app != null) {
            openTaskApp = app
        } else {
            scope.launch {
                if (account.isTasksOrg && accounts.isTasksGuest()) {
                    guestAccountId = account.id
                    showGuestDialog = true
                } else {
                    launchListSettings(account)
                }
            }
        }
    }
}

private val OpenTaskAppSaver = Saver<OpenTaskApp?, List<String>>(
    save = { app -> app?.let { listOf(it.name, it.packageName) } },
    restore = { OpenTaskApp(it[0], it[1]) },
)
