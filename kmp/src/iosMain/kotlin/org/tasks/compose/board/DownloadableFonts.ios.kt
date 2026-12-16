package org.tasks.compose.board

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import org.jetbrains.skia.FontMgr

@Composable
internal actual fun boardFontSources() = BoardFontSources(googleFonts = false, installedFonts = true)

internal actual fun googleFontFamily(name: String): FontFamily? = null

@OptIn(ExperimentalTextApi::class)
internal actual fun installedFontFamily(names: List<String>): FontFamily? =
    names
        .firstOrNull { FontMgr.default.matchFamily(it).count() > 0 }
        ?.let {
            FontFamily(
                SystemFont(it, FontWeight.Normal),
                SystemFont(it, FontWeight.Bold),
            )
        }
