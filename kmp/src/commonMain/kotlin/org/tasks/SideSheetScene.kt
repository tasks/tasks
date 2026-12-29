package org.tasks

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first

class SideSheetHostState(revealed: Boolean) {
    val reveal = Animatable(if (revealed) 1f else 0f)
    internal val registered = mutableStateListOf<NavEntry<NavKey>>()
    val entry: NavEntry<NavKey>? get() = registered.lastOrNull()
}

internal const val SIDE_SHEET_KEY = "org.tasks.SideSheet"

fun sideSheet(): Map<String, Any> = mapOf(SIDE_SHEET_KEY to true)

class SideSheetSceneStrategy(
    private val enabled: Boolean,
    private val host: SideSheetHostState,
    private val expected: () -> Boolean,
) : SceneStrategy<NavKey> {
    override fun SceneStrategyScope<NavKey>.calculateScene(entries: List<NavEntry<NavKey>>): Scene<NavKey>? {
        if (!enabled || entries.size < 2) return null
        val sheet = entries.last()
        if (sheet.metadata[SIDE_SHEET_KEY] != true) return null
        val below = entries.dropLastWhile { it.metadata[SIDE_SHEET_KEY] == true }
        if (below.isEmpty()) return null
        return SideSheetScene(
            key = sheet.contentKey,
            entry = sheet,
            previousEntries = entries.dropLast(1),
            overlaidEntries = below,
            host = host,
            expected = expected,
        )
    }
}

private class SideSheetScene(
    override val key: Any,
    private val entry: NavEntry<NavKey>,
    override val previousEntries: List<NavEntry<NavKey>>,
    override val overlaidEntries: List<NavEntry<NavKey>>,
    private val host: SideSheetHostState,
    private val expected: () -> Boolean,
) : OverlayScene<NavKey> {
    override val entries: List<NavEntry<NavKey>> = listOf(entry)

    override val content: @Composable () -> Unit = {
        DisposableEffect(entry) {
            host.registered.add(entry)
            onDispose { host.registered.remove(entry) }
        }
    }

    override suspend fun onRemove() {
        if (expected()) return
        try {
            host.reveal.animateTo(0f)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
        }
    }

    override fun equals(other: Any?): Boolean =
        other is SideSheetScene &&
            key == other.key &&
            entry == other.entry &&
            previousEntries == other.previousEntries &&
            overlaidEntries == other.overlaidEntries

    override fun hashCode(): Int {
        var result = key.hashCode()
        result = 31 * result + entry.hashCode()
        result = 31 * result + previousEntries.hashCode()
        result = 31 * result + overlaidEntries.hashCode()
        return result
    }
}

@Composable
fun SideSheetHost(
    state: SideSheetHostState,
    width: Dp,
    enabled: Boolean,
    expected: Boolean,
    ready: () -> Boolean,
    onDismiss: () -> Unit,
) {
    if (!enabled) {
        LaunchedEffect(expected) { if (!expected) state.reveal.snapTo(0f) }
        return
    }
    val entry = state.entry ?: return
    val currentReady by rememberUpdatedState(ready)
    LaunchedEffect(entry, expected) {
        if (!expected) return@LaunchedEffect
        if (!currentReady() && state.reveal.targetValue != 1f) state.reveal.snapTo(0f)
        snapshotFlow { currentReady() }.first { it }
        state.reveal.animateTo(1f)
    }
    val focusManager = LocalFocusManager.current
    var holdsFocus by remember { mutableStateOf(false) }
    LaunchedEffect(expected, holdsFocus) {
        if (!expected && holdsFocus) focusManager.clearFocus(force = true)
    }
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    Box(modifier = Modifier.fillMaxSize()) {
        SheetScrim(
            alpha = { state.reveal.value },
            onClick = when {
                !expected -> null
                ready() -> onDismiss
                state.reveal.targetValue == 1f -> ({})
                else -> null
            },
            modifier = Modifier.fillMaxSize(),
        )
        Surface(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(width)
                .fillMaxHeight()
                .graphicsLayer {
                    val hidden = 1f - state.reveal.value
                    translationX = direction * size.width * hidden
                    alpha = if (hidden >= 1f) 0f else 1f
                },
            shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
            shadowElevation = 6.dp,
        ) {
            Box(Modifier.onFocusChanged { holdsFocus = it.hasFocus }) {
                entry.Content()
                if (!expected) {
                    Box(
                        Modifier.matchParentSize().pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetScrim(alpha: () -> Float, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.scrim
    Box(
        modifier = modifier
            .drawBehind { drawRect(color, alpha = 0.32f * alpha()) }
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = null, indication = null, onClick = onClick)
                } else {
                    Modifier
                }
            ),
    )
}
