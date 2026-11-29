package org.tasks.xr

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.MutableState
import kotlinx.coroutines.flow.drop
import androidx.xr.compose.unit.IntVolumeSize
import androidx.xr.compose.subspace.layout.SpatialResizeEventType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import co.touchlab.kermit.Logger
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.xr.compose.subspace.SpatialCurvedRow
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.SubspaceComposable
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.platform.LocalSpatialCapabilities
import androidx.xr.compose.spatial.Orbiter as XrOrbiter
import androidx.xr.compose.spatial.OrbiterPosition
import androidx.xr.compose.spatial.SpatialDialog
import androidx.xr.compose.spatial.SpatialDialogProperties
import androidx.xr.compose.spatial.PlanarEmbeddedSubspace
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialSpacer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.xr.compose.subspace.SpatialMainPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.movable
import androidx.xr.compose.subspace.layout.requiredHeight
import androidx.xr.compose.subspace.layout.requiredWidth
import androidx.xr.compose.subspace.layout.rotate
import androidx.xr.compose.subspace.SpatialBox
import androidx.xr.compose.subspace.SpatialColumn
import androidx.xr.compose.subspace.layout.ResizePolicy
import androidx.xr.compose.subspace.layout.resizable
import androidx.xr.compose.subspace.layout.width
import androidx.xr.runtime.manifest.FEATURE_XR_API_SPATIAL
import androidx.xr.scenecore.Scene
import androidx.xr.scenecore.scene

fun isXrSupported(context: Context): Boolean =
    context.packageManager.hasSystemFeature(FEATURE_XR_API_SPATIAL)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private class XrSpatialControls(
    private val scene: Scene,
    private val activity: Activity?,
    private val spatialUiEnabled: State<Boolean>,
) : SpatialControls {
    override val isFullSpace: Boolean get() = spatialUiEnabled.value

    private var holds = 0

    private val panels = PanelSide.entries.associateWith { mutableStateListOf<SidePanel>() }

    fun panel(side: PanelSide): SidePanel? = panels.getValue(side).lastOrNull()

    override fun requestFullSpace() = request("requestFullSpace") { requestFullSpace() }

    override fun requestHomeSpace() = request("requestHomeSpace") { requestHomeSpace() }

    private inline fun request(name: String, block: Scene.() -> Unit) {
        runCatching { scene.block() }
            .onFailure { Logger.withTag("XrContent").e(it) { "$name failed" } }
    }

    override fun holdFullSpace(): PanelRegistration {
        holds++
        var released = false
        return PanelRegistration {
            if (!released) {
                released = true
                if (--holds == 0 && activity?.isChangingConfigurations != true) {
                    requestHomeSpace()
                }
            }
        }
    }

    override fun showSidePanel(side: PanelSide, panel: SidePanel): PanelRegistration {
        val stack = panels.getValue(side)
        stack.add(panel)
        return PanelRegistration { stack.removeAll { it === panel } }
    }

    @Composable
    override fun Orbiter(anchor: OrbiterAnchor, content: @Composable () -> Unit) {
        XrOrbiter(
            when (anchor) {
                OrbiterAnchor.TOP_CENTER -> OrbiterPosition.TopCenter()
                OrbiterAnchor.TOP_END -> OrbiterPosition.TopEnd()
                OrbiterAnchor.BOTTOM_CENTER -> OrbiterPosition.BottomCenter()
            },
        ) {
            content()
        }
    }

    @Composable
    override fun Dialog(
        onDismiss: () -> Unit,
        options: SpatialDialogOptions,
        content: @Composable () -> Unit,
    ) {
        SpatialDialog(
            onDismissRequest = onDismiss,
            properties = SpatialDialogProperties(
                dismissOnBackPress = options.dismissOnBackPress,
                dismissOnClickOutside = options.dismissOnClickOutside,
                usePlatformDefaultWidth = options.usePlatformDefaultWidth,
            ),
        ) {
            content()
        }
    }
}

@Composable
fun XrContent(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val xrSupported = remember(context) { isXrSupported(context) }
    if (!xrSupported) {
        content()
        return
    }
    XrHost(content)
}

@Composable
private fun XrHost(content: @Composable () -> Unit) {
    val session = LocalSession.current
    val activity = LocalContext.current.findActivity()
    val spatialUiEnabled = rememberUpdatedState(LocalSpatialCapabilities.current.isSpatialUiEnabled)
    val controls = remember(session, activity) {
        session?.let { XrSpatialControls(it.scene, activity, spatialUiEnabled) }
    }
    val userSize = rememberSaveable(stateSaver = VolumeSizeSaver) { mutableStateOf<IntVolumeSize?>(null) }
    if (controls != null) {
        LaunchedEffect(controls) {
            snapshotFlow { controls.isFullSpace }.drop(1).collect { if (!it) userSize.value = null }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
            if (activity?.isFinishing == true) {
                controls.requestHomeSpace()
            }
        }
    }
    val fullSpace = controls?.takeIf { it.isFullSpace }
    CompositionLocalProvider(LocalSpatialControls provides controls) {
        if (fullSpace != null) {
            MainPanel(userSize)
        }
        content()
        if (fullSpace != null) {
            val start = fullSpace.panel(PanelSide.START)
            val end = fullSpace.panel(PanelSide.END)
            val bottom = fullSpace.panel(PanelSide.BOTTOM)
            if (start != null || end != null || bottom != null) {
                SidePanels(start, end, bottom)
            }
        }
    }
}

@Composable
private fun MainPanel(userSize: MutableState<IntVolumeSize?>) {
    Subspace {
        val size = userSize.value
        val density = LocalDensity.current
        SpatialMainPanel(
            SubspaceModifier
                .width(size?.let { with(density) { it.width.toDp() } } ?: 1280.dp)
                .height(size?.let { with(density) { it.height.toDp() } } ?: 960.dp)
                .resizable(
                    resizePolicy = ResizePolicy.system { event ->
                        if (event.type == SpatialResizeEventType.End) userSize.value = event.size
                    },
                )
                .movable()
        )
    }
}

private val VolumeSizeSaver = Saver<IntVolumeSize?, IntArray>(
    save = { it?.let { intArrayOf(it.width, it.height, it.depth) } },
    restore = { IntVolumeSize(it[0], it[1], it[2]) },
)

@Composable
private fun SidePanels(start: SidePanel?, end: SidePanel?, bottom: SidePanel?) {
    val density = LocalDensity.current
    val size = LocalWindowInfo.current.containerSize
    val mainWidth = with(density) { size.width.toDp() }
    val height = with(density) { size.height.toDp() }
    val slot = maxOf(start?.width ?: 0.dp, end?.width ?: 0.dp)
    PlanarEmbeddedSubspace {
        SpatialCurvedRow(
            modifier = SubspaceModifier.requiredWidth(mainWidth + (slot + SIDE_PANEL_GAP) * 2),
            curveRadius = SIDE_PANEL_CURVE_RADIUS,
        ) {
            Gap(slot - (start?.width ?: 0.dp), height)
            start?.let { SidePanelSlot(it, height) }
            Gap(SIDE_PANEL_GAP, height)
            SpatialSpacer(SubspaceModifier.requiredWidth(mainWidth).height(height))
            Gap(SIDE_PANEL_GAP, height)
            end?.let { SidePanelSlot(it, height) }
            Gap(slot - (end?.width ?: 0.dp), height)
        }
        if (bottom != null) {
            val padding = BOTTOM_PANEL_HEIGHT + BOTTOM_PANEL_GAP
            SpatialColumn(
                modifier = SubspaceModifier.requiredHeight(height + padding * 2),
            ) {
                SpatialSpacer(SubspaceModifier.requiredHeight(padding + height + BOTTOM_PANEL_GAP))
                SpatialBox(
                    modifier = SubspaceModifier.rotate(pitch = BOTTOM_PANEL_TILT, yaw = 0f, roll = 0f),
                ) {
                    SpatialPanel(
                        modifier = SubspaceModifier
                            .requiredWidth(bottom.width)
                            .requiredHeight(BOTTOM_PANEL_HEIGHT),
                    ) {
                        bottom.content()
                    }
                }
            }
        }
    }
}

private val SIDE_PANEL_GAP = 24.dp

private val BOTTOM_PANEL_HEIGHT = 72.dp
private val BOTTOM_PANEL_GAP = 16.dp

private const val BOTTOM_PANEL_TILT = -30f

private val SIDE_PANEL_CURVE_RADIUS = 1500.dp

@Composable
@SubspaceComposable
private fun Gap(width: Dp, height: Dp) {
    if (width > 0.dp) {
        SpatialSpacer(SubspaceModifier.requiredWidth(width).height(height))
    }
}

@Composable
@SubspaceComposable
private fun SidePanelSlot(panel: SidePanel, height: Dp) {
    SpatialPanel(
        modifier = SubspaceModifier.requiredWidth(panel.width).height(height),
    ) {
        panel.content()
    }
}
