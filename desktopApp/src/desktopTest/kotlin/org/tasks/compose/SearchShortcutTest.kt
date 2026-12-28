package org.tasks.compose

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(InternalComposeUiApi::class)
class SearchShortcutTest {
    private fun press(
        key: Key,
        type: KeyEventType = KeyEventType.KeyDown,
        ctrl: Boolean = false,
        meta: Boolean = false,
        alt: Boolean = false,
        shift: Boolean = false,
    ) = KeyEvent(
        key = key,
        type = type,
        isCtrlPressed = ctrl,
        isMetaPressed = meta,
        isAltPressed = alt,
        isShiftPressed = shift,
    )

    @Test
    fun controlOpensSearchExceptOnMac() = listOf(Key.K, Key.F).forEach {
        assertTrue(press(it, ctrl = true).isSearchShortcut(isMac = false))
        assertFalse(press(it, ctrl = true).isSearchShortcut(isMac = true))
    }

    @Test
    fun commandOpensSearchOnMac() = listOf(Key.K, Key.F).forEach {
        assertTrue(press(it, meta = true).isSearchShortcut(isMac = true))
        assertFalse(press(it, meta = true).isSearchShortcut(isMac = false))
    }

    @Test
    fun otherCombinationsAreLeftAlone() = listOf(
        press(Key.K),
        press(Key.F),
        press(Key.J, ctrl = true),
        press(Key.K, ctrl = true, shift = true),
        press(Key.K, ctrl = true, alt = true),
        press(Key.K, ctrl = true, meta = true),
        press(Key.K, ctrl = true, type = KeyEventType.KeyUp),
    ).forEach {
        assertEquals("$it", false, it.isSearchShortcut(isMac = false))
    }
}
