package org.tasks.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    val spatial = rememberSpatialDialogHost()
    if (spatial == null) {
        AlertDialog(
            onDismissRequest = onDismissRequest,
            confirmButton = confirmButton,
            modifier = modifier,
            dismissButton = dismissButton,
            icon = icon,
            title = title,
            text = text,
            properties = properties,
        )
        return
    }
    spatial.Dialog(onDismissRequest, properties.toSpatialOptions()) {
        Box(
            modifier = modifier
                .sizeIn(minWidth = DialogMinWidth, maxWidth = DialogMaxWidth, maxHeight = DialogMaxHeight)
                .dialogPaneTitle(),
            propagateMinConstraints = true,
        ) {
            SpatialAlertDialogContent(
                confirmButton = confirmButton,
                dismissButton = dismissButton,
                icon = icon,
                title = title,
                text = text,
            )
        }
    }
}

@Composable
private fun SpatialAlertDialogContent(
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)?,
    icon: @Composable (() -> Unit)?,
    title: @Composable (() -> Unit)?,
    text: @Composable (() -> Unit)?,
) {
    Surface(
        shape = AlertDialogDefaults.shape,
        color = AlertDialogDefaults.containerColor,
        tonalElevation = AlertDialogDefaults.TonalElevation,
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            icon?.let {
                ProvideContent(AlertDialogDefaults.iconContentColor, null) {
                    Box(Modifier.padding(bottom = 16.dp).align(Alignment.CenterHorizontally)) {
                        it()
                    }
                }
            }
            title?.let {
                ProvideContent(AlertDialogDefaults.titleContentColor, MaterialTheme.typography.headlineSmall) {
                    Box(
                        Modifier
                            .padding(bottom = 16.dp)
                            .align(if (icon == null) Alignment.Start else Alignment.CenterHorizontally)
                    ) {
                        it()
                    }
                }
            }
            text?.let {
                ProvideContent(AlertDialogDefaults.textContentColor, MaterialTheme.typography.bodyMedium) {
                    Box(
                        Modifier
                            .weight(1f, fill = false)
                            .padding(bottom = 24.dp)
                            .align(Alignment.Start)
                    ) {
                        it()
                    }
                }
            }
            Box(Modifier.align(Alignment.End)) {
                ProvideContent(MaterialTheme.colorScheme.primary, MaterialTheme.typography.labelLarge) {
                    DialogButtons(dismissButton, confirmButton)
                }
            }
        }
    }
}

@Composable
private fun ProvideContent(color: Color, style: TextStyle?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides color) {
        if (style == null) content() else ProvideTextStyle(style, content)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogButtons(
    dismissButton: @Composable (() -> Unit)?,
    confirmButton: @Composable () -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        dismissButton?.invoke()
        confirmButton()
    }
}

private val DialogMinWidth = 280.dp
private val DialogMaxWidth = 560.dp
private val DialogMaxHeight = 560.dp
