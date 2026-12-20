package org.tasks.compose

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

class CollapsingHeader : NestedScrollConnection {
    var height by mutableIntStateOf(0)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    val bottom: Float
        get() = height + offset

    fun resize(height: Int) {
        val hidden = this.height > 0 && offset <= -this.height
        this.height = height
        if (hidden) offset = -height.toFloat() else move(0f)
    }

    fun expand() {
        offset = 0f
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y > 0f) {
            move(available.y)
        }
        return Offset.Zero
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed.y < 0f) {
            move(consumed.y)
        }
        return Offset.Zero
    }

    private fun move(delta: Float) {
        offset = (offset + delta).coerceIn(-height.toFloat(), 0f)
    }
}
