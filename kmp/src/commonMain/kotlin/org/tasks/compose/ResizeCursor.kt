package org.tasks.compose

import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

expect fun Modifier.horizontalResizeCursor(): Modifier

expect val ResizeHandleTargetWidth: Dp
