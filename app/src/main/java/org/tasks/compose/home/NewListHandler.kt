package org.tasks.compose.home

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity.RESULT_OK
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
import com.todoroo.astrid.activity.MainActivity
import com.todoroo.astrid.activity.intent
import kotlinx.coroutines.launch
import org.tasks.billing.PurchaseActivity
import org.tasks.billing.PurchaseActivity.Companion.EXTRA_NAME_YOUR_PRICE
import org.tasks.billing.PurchaseActivity.Companion.EXTRA_SOURCE
import org.tasks.ListSettingsHost
import org.tasks.ListSettingsRequest
import org.tasks.compose.GuestCreateListDialog
import org.tasks.compose.TasksAlertDialog
import org.tasks.data.NewListAccounts
import org.tasks.data.NewListAction
import org.tasks.data.OpenTaskApp
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.newListAction
import org.tasks.filters.Filter

@Composable
fun rememberNewListHandler(
    accounts: NewListAccounts,
    onResult: (Filter?) -> Unit,
): (CaldavAccount) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnResult by rememberUpdatedState(onResult)
    var newListAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    fun launchListSettings(account: CaldavAccount) {
        newListAccountId = account.id
    }
    newListAccountId?.let { accountId ->
        ListSettingsHost(
            request = ListSettingsRequest.NewList(accountId),
            onDismiss = { filter ->
                newListAccountId = null
                currentOnResult(filter)
            },
            onDeleted = {
                newListAccountId = null
                currentOnResult(null)
            },
            onSubscribe = { source ->
                context.startActivity(
                    Intent(context, PurchaseActivity::class.java).putExtra(EXTRA_SOURCE, source)
                )
            },
            onAddAccount = {
                newListAccountId = null
                context.startActivity(
                    MainActivity.intent(context).putExtra(MainActivity.OPEN_ADD_ACCOUNT, true)
                )
                currentOnResult(null)
            },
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
        TasksAlertDialog(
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
        GuestCreateListDialog(
            onUpgrade = {
                showGuestDialog = false
                guestPurchase.launch(
                    Intent(context, PurchaseActivity::class.java)
                        .putExtra(EXTRA_SOURCE, "guest_create_list")
                        .putExtra(EXTRA_NAME_YOUR_PRICE, false)
                )
            },
            onLocalLists = {
                showGuestDialog = false
                guestAccountId = null
                scope.launch { launchListSettings(accounts.getOrCreateLocalAccount()) }
            },
            onDismiss = {
                showGuestDialog = false
                guestAccountId = null
                currentOnResult(null)
            },
        )
    }

    return { account ->
        scope.launch {
            when (val action = accounts.newListAction(account)) {
                is NewListAction.OpenInTaskApp -> openTaskApp = action.app
                is NewListAction.GuestUpgrade -> {
                    guestAccountId = action.account.id
                    showGuestDialog = true
                }
                is NewListAction.ListSettings -> launchListSettings(action.account)
                NewListAction.Unavailable -> currentOnResult(null)
            }
        }
    }
}

private val OpenTaskAppSaver = Saver<OpenTaskApp?, List<String>>(
    save = { app -> app?.let { listOf(it.name, it.packageName) } },
    restore = { OpenTaskApp(it[0], it[1]) },
)
