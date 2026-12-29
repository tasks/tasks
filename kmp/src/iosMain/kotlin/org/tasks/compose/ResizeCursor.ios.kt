package org.tasks.compose

import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

actual fun Modifier.horizontalResizeCursor(): Modifier = this

actual val ResizeHandleTargetWidth: Dp = 48.dp
