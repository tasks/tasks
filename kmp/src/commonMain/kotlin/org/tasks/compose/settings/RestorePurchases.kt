package org.tasks.compose.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import org.jetbrains.compose.resources.stringResource
import org.tasks.billing.StripePurchases
import org.tasks.compose.accounts.Platform
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.add_platform_account
import tasks.kmp.generated.resources.caldav
import tasks.kmp.generated.resources.etesync
import tasks.kmp.generated.resources.gtasks_GPr_header

@Composable
fun StripePurchases.rememberRestoreCallbacks(
    requireCloud: Boolean,
    onUpgrade: () -> Unit,
): StripeRestoreCallbacks = remember(this, requireCloud, onUpgrade) {
    StripeRestoreCallbacks(
        onRequestCode = { email -> requestRestoreCode(email) },
        onVerifyCode = { email, code -> verifyRestoreCode(email, code) },
        onRestored = { purchase, covered, terms ->
            restore(
                purchase = purchase,
                covered = covered,
                terms = terms,
                requireCloud = requireCloud,
            )
        },
        onUpgrade = onUpgrade,
    )
}

@Composable
fun restoreSuccessButtonText(source: String?): String? {
    val platform = when (source?.let(Platform::fromSource)) {
        Platform.CALDAV -> Res.string.caldav
        Platform.ETEBASE -> Res.string.etesync
        Platform.GOOGLE_TASKS -> Res.string.gtasks_GPr_header
        Platform.MICROSOFT,
        Platform.DAVX5,
        Platform.TASKS_ORG,
        null -> return null
    }
    return stringResource(Res.string.add_platform_account, stringResource(platform))
}
