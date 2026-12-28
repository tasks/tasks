package org.tasks

import androidx.navigation3.runtime.NavEntry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneTransitionsTest {
    private fun entry(key: String) = NavEntry(key) {}

    private val list = entry("list")
    private val editor = entry("editor")

    @Test
    fun openingATaskBesideTheListIsARepane() {
        assertTrue(keepsAnEntryOnScreen(listOf(list), listOf(list, editor)))
    }

    @Test
    fun closingATaskBesideTheListIsARepane() {
        assertTrue(keepsAnEntryOnScreen(listOf(list, editor), listOf(list)))
    }

    @Test
    fun replacingTheListWithTheEditorAnimates() {
        assertFalse(keepsAnEntryOnScreen(listOf(list), listOf(editor)))
    }
}
