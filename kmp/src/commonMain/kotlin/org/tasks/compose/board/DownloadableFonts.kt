package org.tasks.compose.board

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

@Composable
internal expect fun boardFontSources(): BoardFontSources

internal expect fun googleFontFamily(name: String): FontFamily?

internal expect fun installedFontFamily(names: List<String>): FontFamily?
