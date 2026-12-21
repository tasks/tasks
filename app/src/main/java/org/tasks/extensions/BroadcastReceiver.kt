package org.tasks.extensions

import android.content.BroadcastReceiver
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

private val vivoFinishesAsyncBroadcasts =
    Build.MANUFACTURER.equals("vivo", ignoreCase = true) &&
            Build.VERSION.SDK_INT in Build.VERSION_CODES.S..Build.VERSION_CODES.TIRAMISU

fun BroadcastReceiver.launchAsync(
    scope: CoroutineScope,
    context: CoroutineContext = EmptyCoroutineContext,
    block: suspend CoroutineScope.() -> Unit,
) {
    val pendingResult = if (vivoFinishesAsyncBroadcasts) null else goAsync()
    scope.launch(context) {
        try {
            block()
        } finally {
            pendingResult?.finish()
        }
    }
}
