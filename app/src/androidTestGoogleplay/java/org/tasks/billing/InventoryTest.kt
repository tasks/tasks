package org.tasks.billing

import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.LocalBroadcastManager
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.injection.ApplicationScope
import org.tasks.injection.InjectingTestCase
import org.tasks.preferences.Preferences
import org.tasks.service.UpgradeState
import javax.inject.Inject

@HiltAndroidTest
class InventoryTest : InjectingTestCase() {

    @Inject lateinit var preferences: Preferences
    @Inject lateinit var localBroadcastManager: LocalBroadcastManager
    @Inject lateinit var playPurchases: PlayPurchases
    @Inject lateinit var subscriptionProvider: SubscriptionProvider
    @Inject lateinit var stripePurchases: dagger.Lazy<StripePurchases>
    @Inject lateinit var caldavDao: CaldavDao
    @Inject @ApplicationScope lateinit var scope: CoroutineScope
    @Inject lateinit var upgradeState: UpgradeState

    @Test
    fun hasTasksAccount() = runBlocking {
        caldavDao.insert(
            CaldavAccount(
                accountType = CaldavAccount.TYPE_TASKS,
                url = "https://caldav.tasks.org/calendars/",
            )
        )

        assertTrue(inventory().queryTasksAccount())
    }

    @Test
    fun hasTasksAccountWithCaldav() = runBlocking {
        caldavDao.insert(
            CaldavAccount(
                accountType = CaldavAccount.TYPE_CALDAV,
                url = "https://caldav.tasks.org/calendars/",
            )
        )

        assertTrue(inventory().queryTasksAccount())
    }

    @Test
    fun theFlagFollowsTheAccountsTable() = runBlocking {
        upgradeState.ready()
        val inventory = inventory()

        caldavDao.insert(
            CaldavAccount(
                accountType = CaldavAccount.TYPE_TASKS,
                url = "https://caldav.tasks.org/calendars/",
            )
        )

        assertTrue(withTimeout(5_000) { inventory.tasksAccount.first { it } })
    }

    private fun inventory() = Inventory(
        scope,
        preferences,
        playPurchases,
        subscriptionProvider,
        stripePurchases,
        localBroadcastManager,
        caldavDao,
        upgradeState,
    )
}
