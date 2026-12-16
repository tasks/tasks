package org.tasks.compose.board

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertNotEquals
import org.junit.Test

class BundledBoardFontsTest {
    private val measurer = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr)

    private fun width(family: FontFamily, weight: FontWeight = FontWeight.Normal) =
        measurer.measure(
            "The quick brown fox jumps over the lazy dog",
            TextStyle(fontFamily = family, fontWeight = weight, fontSize = 20.sp),
        ).size.width

    @Test
    fun everyGoogleFontDrawsInItsOwnTypeface() {
        val default = width(FontFamily.SansSerif)
        BoardFont.entries.filter { it.googleFont != null }.forEach { font ->
            assertNotEquals(font.name, default, width(font.family))
        }
    }

    @Test
    fun caveatHasABoldWeight() {
        val family = BoardFont.CAVEAT.family
        assertNotEquals(width(family), width(family, FontWeight.Bold))
    }
}
