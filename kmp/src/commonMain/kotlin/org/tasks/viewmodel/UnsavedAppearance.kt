package org.tasks.viewmodel

import androidx.lifecycle.SavedStateHandle

internal class UnsavedAppearance(
    private val handle: SavedStateHandle?,
    private val originalName: String,
    private val originalColor: Int,
    private val originalIcon: String,
) {
    val name: String get() = handle?.get<String>(NAME) ?: originalName
    val color: Int get() = handle?.get<Int>(COLOR) ?: originalColor
    val icon: String get() = handle?.get<String>(ICON) ?: originalIcon

    fun save(name: String, color: Int, icon: String) {
        val handle = handle ?: return
        handle.keepIfEdited(NAME, name, originalName)
        handle.keepIfEdited(COLOR, color, originalColor)
        handle.keepIfEdited(ICON, icon, originalIcon)
    }

    private fun <T> SavedStateHandle.keepIfEdited(key: String, value: T, original: T) {
        if (value == original) remove<T>(key) else set(key, value)
    }

    private companion object {
        const val NAME = "name"
        const val COLOR = "color"
        const val ICON = "icon"
    }
}
