package org.tasks.compose.board

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

@Composable
internal actual fun boardFontSources() = BoardFontSources(googleFonts = true, installedFonts = false)

private val bundledFonts = mapOf(
    "Caveat" to listOf("Caveat-Regular.ttf" to FontWeight.Normal, "Caveat-Bold.ttf" to FontWeight.Bold),
    "Patrick Hand" to listOf("PatrickHand-Regular.ttf" to FontWeight.Normal),
    "Permanent Marker" to listOf("PermanentMarker-Regular.ttf" to FontWeight.Normal),
    "Indie Flower" to listOf("IndieFlower-Regular.ttf" to FontWeight.Normal),
    "Kalam" to listOf("Kalam-Regular.ttf" to FontWeight.Normal, "Kalam-Bold.ttf" to FontWeight.Bold),
    "Architects Daughter" to listOf("ArchitectsDaughter-Regular.ttf" to FontWeight.Normal),
    "Gochi Hand" to listOf("GochiHand-Regular.ttf" to FontWeight.Normal),
    "Shadows Into Light" to listOf("ShadowsIntoLight-Regular.ttf" to FontWeight.Normal),
    "Gloria Hallelujah" to listOf("GloriaHallelujah-Regular.ttf" to FontWeight.Normal),
    "Coming Soon" to listOf("ComingSoon-Regular.ttf" to FontWeight.Normal),
    "Comic Neue" to listOf("ComicNeue-Regular.ttf" to FontWeight.Normal, "ComicNeue-Bold.ttf" to FontWeight.Bold),
    "Special Elite" to listOf("SpecialElite-Regular.ttf" to FontWeight.Normal),
    "Courier Prime" to listOf(
        "CourierPrime-Regular.ttf" to FontWeight.Normal,
        "CourierPrime-Bold.ttf" to FontWeight.Bold,
    ),
    "Cutive Mono" to listOf("CutiveMono-Regular.ttf" to FontWeight.Normal),
)

internal fun bundledFontFiles(name: String): List<String>? =
    bundledFonts[name]?.map { (file, _) -> "board-fonts/$file" }

internal actual fun googleFontFamily(name: String): FontFamily? =
    bundledFonts[name]?.let { fonts ->
        FontFamily(fonts.map { (file, weight) -> Font(resource = "board-fonts/$file", weight = weight) })
    }

internal actual fun installedFontFamily(names: List<String>): FontFamily? = null
