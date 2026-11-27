package org.tasks.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.jetbrains.compose.resources.stringResource
import org.tasks.xr.LocalSpatialControls
import org.tasks.xr.SpatialControls
import org.tasks.xr.SpatialDialogOptions
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.dialog_pane_title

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
private fun Modifier.dialogPaneTitle(): Modifier {
    val title = stringResource(Res.string.dialog_pane_title)
    return semantics { paneTitle = title }
}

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksBasicAlertDialog(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val spatial = rememberSpatialDialogHost()
    if (spatial == null) {
        BasicAlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            properties = properties,
            content = content,
        )
        return
    }
    spatial.Dialog(onDismissRequest, properties.toSpatialOptions()) {
        Box(
            modifier = modifier
                .sizeIn(minWidth = DialogMinWidth, maxWidth = DialogMaxWidth)
                .dialogPaneTitle(),
            propagateMinConstraints = true,
        ) {
            content()
        }
    }
}

private val DialogMinWidth = 280.dp
private val DialogMaxWidth = 560.dp
