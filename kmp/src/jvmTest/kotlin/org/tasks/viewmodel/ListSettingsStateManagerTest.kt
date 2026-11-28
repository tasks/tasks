package org.tasks.viewmodel

import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavCalendar

class ListSettingsStateManagerTest {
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
}
