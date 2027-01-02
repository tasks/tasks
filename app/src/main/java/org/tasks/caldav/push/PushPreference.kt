package org.tasks.caldav.push

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.tasks.R
import org.tasks.compose.settings.SettingsContentPadding
import org.tasks.compose.settings.SettingsItemCard
import org.tasks.compose.settings.SwitchPreferenceRow
import org.tasks.data.entity.CaldavAccount
import org.unifiedpush.android.connector.LinkActivityHelper
import org.unifiedpush.android.connector.UnifiedPush

@Composable
internal fun PushPreference(account: CaldavAccount, manager: DavPushManager) {
    val activity = LocalActivity.current ?: return
    if (https(account.url ?: return) == null) return
    val registration by remember(account) { manager.setting(account) }.collectAsStateWithLifecycle(null)
    SettingsItemCard(modifier = Modifier.padding(horizontal = SettingsContentPadding)
        .padding(top = SettingsContentPadding)) {
        SwitchPreferenceRow(
            title = stringResource(R.string.dav_push_title),
            summary = stringResource(when {
                registration == null -> R.string.dav_push_opt_in
                registration?.leases.isNullOrEmpty() -> R.string.dav_push_waiting
                else -> R.string.dav_push_active
            }),
            checked = registration != null,
            indent = false,
            onCheckedChange = { checked ->
                if (!checked) {
                    manager.dispatch { disable(account) }
                } else {
                    selectDistributor(activity) { available ->
                        if (available) manager.dispatch { enable(account) }
                        else Toast.makeText(activity, R.string.dav_push_missing, Toast.LENGTH_LONG).show()
                    }
                }
            },
        )
    }
}

// Android excludes freshly installed, never-started packages from registration broadcasts.
// Use the connector's link flow for a single stopped distributor before scheduling discovery.
internal fun selectDistributor(activity: Activity, result: (Boolean) -> Unit) {
    UnifiedPush.tryUseCurrentOrDefaultDistributor(activity) { selected ->
        val distributor = UnifiedPush.getSavedDistributor(activity)
        if (!selected || distributor == null) {
            result(false)
        } else {
            val ready = runCatching {
                val flags = activity.packageManager.getApplicationInfo(distributor, 0).flags
                flags and ApplicationInfo.FLAG_STOPPED == 0 ||
                    (UnifiedPush.getDistributors(activity).singleOrNull() == distributor &&
                        LinkActivityHelper(activity).startLinkActivityForResult())
            }.getOrDefault(false)
            result(ready)
        }
    }
}
