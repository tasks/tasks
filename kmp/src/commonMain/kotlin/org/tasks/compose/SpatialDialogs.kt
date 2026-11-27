package org.tasks.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.tasks.xr.LocalSpatialControls
import org.tasks.xr.SpatialControls
import org.tasks.xr.SpatialDialogOptions

@Composable
internal fun rememberSpatialDialogHost(): SpatialControls? {
    val controls = LocalSpatialControls.current ?: return null
    // dialogs keep their initial mode to prevent state loss
    return remember(controls) { controls.takeIf { it.isFullSpace } }
}

private fun DialogProperties.toSpatialOptions() = SpatialDialogOptions(
    dismissOnBackPress = dismissOnBackPress,
    dismissOnClickOutside = dismissOnClickOutside,
    usePlatformDefaultWidth = usePlatformDefaultWidth,
)

@Composable
fun TasksDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val spatial = rememberSpatialDialogHost()
    if (spatial == null) {
        Dialog(onDismissRequest = onDismissRequest, properties = properties, content = content)
        return
    }
    spatial.Dialog(onDismissRequest, properties.toSpatialOptions()) {
        Box(Modifier.dialogPaneTitle(), propagateMinConstraints = true) {
            content()
        }
    }
}
