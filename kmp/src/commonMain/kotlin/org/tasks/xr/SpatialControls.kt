package org.tasks.xr

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp

enum class OrbiterAnchor { TOP_CENTER, TOP_END, BOTTOM_CENTER }

enum class PanelSide { START, END, BOTTOM }

class SidePanel(val width: Dp, val content: @Composable () -> Unit)

fun interface PanelRegistration {
    fun release()
}

data class SpatialDialogOptions(
    val dismissOnBackPress: Boolean = true,
    val dismissOnClickOutside: Boolean = true,
    val usePlatformDefaultWidth: Boolean = true,
)

@Stable
interface SpatialControls {
    val isFullSpace: Boolean

    fun requestFullSpace()

    fun requestHomeSpace()

    fun requestWidePanel(): PanelRegistration

    fun showSidePanel(side: PanelSide, panel: SidePanel): PanelRegistration

    @Composable
    fun Orbiter(anchor: OrbiterAnchor, content: @Composable () -> Unit)

    @Composable
    fun Dialog(
        onDismiss: () -> Unit,
        options: SpatialDialogOptions,
        content: @Composable () -> Unit,
    )
}

val LocalSpatialControls = compositionLocalOf<SpatialControls?> { null }
