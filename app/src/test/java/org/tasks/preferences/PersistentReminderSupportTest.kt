package org.tasks.preferences

import android.app.AppOpsManager
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.tasks.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@Suppress("DEPRECATION")
class PersistentReminderSupportTest {
    private val appOps: AppOpsManager = mock()
    private val context: Context = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
        override fun getSystemService(name: String): Any? =
            if (name == APP_OPS_SERVICE) appOps else super.getSystemService(name)
    }
    private val preferences = Preferences(context, "persistent-reminder-test")

    private fun checkExemption() = appOps.unsafeCheckOpNoThrow(
        "android:system_exempt_from_dismissible_notifications",
        context.applicationInfo.uid,
        context.packageName,
    )

    @Test
    @Config(sdk = [33])
    fun `Android 13 keeps the existing default and user choice`() {
        assertEquals(true, preferences.persistentRemindersAvailable())
        assertTrue(preferences.usePersistentReminders())
        preferences.setBoolean(R.string.p_rmd_persistent, false)
        assertFalse(preferences.usePersistentReminders())
    }

    @Test
    fun `allowed exemption honors a saved off setting`() {
        whenever(checkExemption()).thenReturn(AppOpsManager.MODE_ALLOWED)
        assertEquals(true, preferences.persistentRemindersAvailable())
        assertTrue(preferences.usePersistentReminders())
        preferences.setBoolean(R.string.p_rmd_persistent, false)
        assertFalse(preferences.usePersistentReminders())
    }

    @Test
    fun `denied exemption leaves the saved choice intact`() {
        whenever(checkExemption()).thenReturn(AppOpsManager.MODE_IGNORED)
        preferences.setBoolean(R.string.p_rmd_persistent, true)
        assertEquals(false, preferences.persistentRemindersAvailable())
        assertFalse(preferences.usePersistentReminders())

        whenever(checkExemption()).thenReturn(AppOpsManager.MODE_ALLOWED)
        assertTrue(preferences.usePersistentReminders())
    }

    @Test
    fun `unreadable exemption allows opt in without changing the default`() {
        whenever(checkExemption()).thenThrow(IllegalArgumentException::class.java)
        assertNull(preferences.persistentRemindersAvailable())
        assertFalse(preferences.usePersistentReminders())

        preferences.setBoolean(R.string.p_rmd_persistent, true)
        assertTrue(preferences.usePersistentReminders())
    }

    @Test
    fun `an AppOps error is not treated as a confirmed denial`() {
        whenever(checkExemption()).thenReturn(AppOpsManager.MODE_ERRORED)
        assertNull(preferences.persistentRemindersAvailable())
    }

    @Test
    fun `the default AppOps mode does not grant the exemption`() {
        whenever(checkExemption()).thenReturn(AppOpsManager.MODE_DEFAULT)
        assertEquals(false, preferences.persistentRemindersAvailable())
        assertFalse(preferences.usePersistentReminders())
    }
}
