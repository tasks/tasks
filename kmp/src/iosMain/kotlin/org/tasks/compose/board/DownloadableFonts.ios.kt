package org.tasks.compose.board

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

@Composable
internal actual fun downloadableFontsSupported(): Boolean = false

internal actual fun googleFontFamily(name: String): FontFamily? = null
