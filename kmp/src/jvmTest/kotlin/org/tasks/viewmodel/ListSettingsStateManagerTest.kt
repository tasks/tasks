package org.tasks.viewmodel

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar

class ListSettingsStateManagerTest {
    private val calendar = CaldavCalendar(name = "Work", color = 1, icon = "list")

    private fun manager(saved: SavedStateHandle?) = ListSettingsStateManager(
        isDark = false,
        purchaseState = FakePurchaseState(),
        account = CaldavAccount(),
        calendar = calendar,
        savedState = saved,
    )

    @Test
    fun unsavedEditsComeBackAfterTheProcessIsRecreated() {
        val saved = SavedStateHandle()
        manager(saved).apply {
            setName("Home")
            selectColor(2)
            selectIcon("home")
        }

        val restored = manager(saved).state.value

        assertEquals("Home", restored.name)
        assertEquals(2, restored.color)
        assertEquals("home", restored.icon)
        assertTrue(restored.hasChanges)
    }

    @Test
    fun nothingSavedStartsFromTheList() {
        val state = manager(SavedStateHandle()).state.value

        assertEquals("Work", state.name)
        assertEquals(1, state.color)
        assertEquals("list", state.icon)
    }

    @Test
    fun aPurchaseMadeBehindTheDialogUnlocksItWhenRefreshed() {
        val purchases = FakePurchaseState()
        val manager = ListSettingsStateManager(
            isDark = false,
            purchaseState = purchases,
            account = CaldavAccount(),
            calendar = CaldavCalendar(),
        )
        manager.openIconPicker()

        purchases.hasPro = true
        manager.refreshPro()

        assertTrue(manager.state.value.hasPro)
        assertTrue(manager.state.value.showIconPicker)
    }

    @Test
    fun aListThatWasNotEditedSavesNothing() {
        val saved = SavedStateHandle()
        manager(saved).apply {
            openColorPicker()
            closeColorPicker()
            dismissSnackbar()
        }

        assertTrue(saved.keys().isEmpty())
    }

    @Test
    fun anEditChangedBackIsNotSaved() {
        val saved = SavedStateHandle()
        manager(saved).apply {
            setName("Home")
            setName("Work")
        }

        assertTrue(saved.keys().isEmpty())
    }

    @Test
    fun anEditStaysSavedAfterTheDialogSavesTheList() {
        val saved = SavedStateHandle()
        manager(saved).apply {
            setName("Home")
            update { it.copy(calendar = calendar.copy(name = "Home")) }
        }

        assertEquals("Home", manager(saved).state.value.name)
    }
}
