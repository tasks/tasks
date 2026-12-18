package org.tasks.compose

import androidx.compose.ui.unit.Dp

fun resolvePersistedWidth(dragged: Dp, stored: Dp, maxWidth: Dp): Dp =
    if (dragged >= maxWidth && stored > dragged) stored else dragged
