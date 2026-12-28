package org.tasks.compose.board

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class StaggeredTallItemScrollTest {
    private fun scrollToEnd(filler: Boolean): List<Int> {
        val offsets = mutableListOf<Int>()
        runComposeUiTest {
            val state = LazyStaggeredGridState()
            setContent {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    state = state,
                    modifier = Modifier.size(400.dp, 500.dp),
                ) {
                    item(key = "header", span = StaggeredGridItemSpan.FullLine) {
                        Box(Modifier.fillMaxWidth().height(30.dp))
                    }
                    item(key = 1L) { Box(Modifier.animateItem().fillMaxWidth().height(3000.dp)) }
                    if (filler) item(key = "filler") { Spacer(Modifier.fillMaxWidth()) }
                }
            }
            repeat(32) {
                runOnIdle<Unit> { runBlocking { state.scrollBy(100f) } }
                waitForIdle()
                offsets.add(state.firstVisibleItemScrollOffset)
            }
        }
        return offsets
    }

    @Test
    fun fillerLetsLoneCardUnderHeaderScrollToBottom() {
        val offsets = scrollToEnd(filler = true)
        assertEquals(offsets.sorted(), offsets)
        assertEquals(2500, offsets.last())
    }

    @Test
    fun composeStillBouncesWithoutFiller() {
        val offsets = scrollToEnd(filler = false)
        assertNotEquals(offsets.sorted(), offsets)
    }
}
