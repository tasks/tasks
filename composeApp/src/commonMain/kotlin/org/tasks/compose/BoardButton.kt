package org.tasks.compose

internal expect val platformShowsBoardButton: Boolean

internal fun showBoardButton(spatial: Boolean): Boolean = spatial || platformShowsBoardButton
