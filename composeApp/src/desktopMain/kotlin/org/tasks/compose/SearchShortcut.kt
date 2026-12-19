package org.tasks.compose

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

private val IS_MAC = System.getProperty("os.name").startsWith("Mac")

fun KeyEvent.isSearchShortcut(isMac: Boolean = IS_MAC): Boolean =
    type == KeyEventType.KeyDown &&
            (key == Key.K || key == Key.F) &&
            isMetaPressed == isMac &&
            isCtrlPressed == !isMac &&
            !isAltPressed &&
            !isShiftPressed
