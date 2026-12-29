package org.tasks.compose

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.unit.IntSize

fun Modifier.sharedHorizontalDrag(
    interactionSource: MutableInteractionSource,
    onDelta: (Float) -> Unit,
    onDragStopped: () -> Unit,
): Modifier = this then SharedHorizontalDragElement(interactionSource, onDelta, onDragStopped)

private data class SharedHorizontalDragElement(
    val interactionSource: MutableInteractionSource,
    val onDelta: (Float) -> Unit,
    val onDragStopped: () -> Unit,
) : ModifierNodeElement<SharedHorizontalDragNode>() {
    override fun create() = SharedHorizontalDragNode(interactionSource, onDelta, onDragStopped)

    override fun update(node: SharedHorizontalDragNode) {
        node.interactionSource = interactionSource
        node.onDelta = onDelta
        node.onDragStopped = onDragStopped
    }
}

private class SharedHorizontalDragNode(
    var interactionSource: MutableInteractionSource,
    var onDelta: (Float) -> Unit,
    var onDragStopped: () -> Unit,
) : DelegatingNode(), PointerInputModifierNode {
    private var drag: DragInteraction.Start? = null

    private val input = delegate(
        SuspendingPointerInputModifierNode {
            detectHorizontalDragGestures(
                onDragStart = {
                    DragInteraction.Start().also {
                        drag = it
                        interactionSource.tryEmit(it)
                    }
                },
                onDragEnd = { finish(cancelled = false) },
                onDragCancel = { finish(cancelled = true) },
                onHorizontalDrag = { change, amount ->
                    change.consume()
                    onDelta(amount)
                },
            )
        }
    )

    private fun finish(cancelled: Boolean) {
        drag?.let {
            interactionSource.tryEmit(if (cancelled) DragInteraction.Cancel(it) else DragInteraction.Stop(it))
        }
        drag = null
        onDragStopped()
    }

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) =
        input.onPointerEvent(pointerEvent, pass, bounds)

    override fun onCancelPointerInput() = input.onCancelPointerInput()

    override fun sharePointerInputWithSiblings() = true}
