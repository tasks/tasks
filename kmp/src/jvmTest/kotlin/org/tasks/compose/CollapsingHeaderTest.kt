package org.tasks.compose

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertEquals
import org.junit.Test

class CollapsingHeaderTest {
    private val header = CollapsingHeader().apply { resize(111) }

    private fun scroll(y: Float) =
        header.onPostScroll(Offset(0f, y), Offset.Zero, NestedScrollSource.UserInput)

    @Test
    fun staysHiddenWhenItsHeightChanges() {
        scroll(-500f)

        header.resize(64)
        assertEquals(-64f, header.offset)

        header.resize(111)
        assertEquals(-111f, header.offset)
    }

    @Test
    fun staysPutWhenPartlyHidden() {
        scroll(-20f)

        header.resize(64)
        header.resize(111)

        assertEquals(-20f, header.offset)
    }

    @Test
    fun staysExpandedWhenItsHeightChanges() {
        header.resize(64)
        header.resize(111)

        assertEquals(0f, header.offset)
    }
}
