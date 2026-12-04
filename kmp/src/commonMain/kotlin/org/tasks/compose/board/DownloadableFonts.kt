package org.tasks.compose.board

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

@Composable
internal expect fun downloadableFontsSupported(): Boolean

internal expect fun googleFontFamily(name: String): FontFamily?
