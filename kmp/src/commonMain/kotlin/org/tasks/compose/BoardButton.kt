package org.tasks.compose

internal expect fun platformShowsBoardButton(mediumWindow: Boolean): Boolean

internal fun showBoardButton(spatial: Boolean, xr: Boolean, mediumWindow: Boolean): Boolean =
    spatial || xr || platformShowsBoardButton(mediumWindow)
