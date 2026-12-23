package org.tasks.jobs

import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import dagger.hilt.internal.GeneratedComponent
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.mockito.Mockito.withSettings
import org.tasks.analytics.Firebase
import org.tasks.billing.Inventory
import org.tasks.billing.PlayBilling
import org.tasks.billing.PlayBillingUnavailableException
import org.tasks.billing.PlayBillingUnrecoverableException
import org.tasks.billing.PlayProductInfo
import org.tasks.billing.PlayPurchase
import org.tasks.injection.UpgradeStateEntryPoint
import org.tasks.service.UpgradeState

class UpdatePurchaseWorkTest {
    private lateinit var context: Context
    private lateinit var workerParams: WorkerParameters
    private lateinit var firebase: Firebase
    private lateinit var inventory: Inventory
    private var queryError: Exception? = null

    private val billing = object : PlayBilling {
        override suspend fun queryPurchases() {
            queryError?.let { throw it }
        }

        override suspend fun products(skus: List<String>): List<PlayProductInfo> = emptyList()

        override suspend fun launchPurchaseFlow(
            activity: Activity,
            sku: String,
            subscription: Boolean,
            oldPurchaseToken: String?,
        ) {}

        override suspend fun acknowledge(purchase: PlayPurchase) {}

        override suspend fun consume(purchase: PlayPurchase) {}
    }

    @Before
    fun setUp() {
        val upgradeState = UpgradeState().apply { ready() }
        val app = mock(
            Application::class.java,
            withSettings().extraInterfaces(
                GeneratedComponent::class.java,
                UpgradeStateEntryPoint::class.java,
            ),
        )
        `when`(app.applicationContext).thenReturn(app)
        `when`((app as UpgradeStateEntryPoint).upgradeState).thenReturn(upgradeState)

        context = mock(Context::class.java)
        `when`(context.applicationContext).thenReturn(app)

        workerParams = mock(WorkerParameters::class.java)
        firebase = mock(Firebase::class.java)
        inventory = mock(Inventory::class.java)
        queryError = null
        `when`(inventory.purchases).thenReturn(emptyMap())
        `when`(inventory.isInGracePeriod).thenReturn(false)
        `when`(workerParams.runAttemptCount).thenReturn(0)
    }

    private fun newWorker() = UpdatePurchaseWork(
        context,
        workerParams,
        firebase,
        inventory,
        billing,
    )

    @Test
    fun failsImmediatelyOnUnrecoverableError() {
        queryError = PlayBillingUnrecoverableException("BILLING_UNAVAILABLE")

        assertEquals(ListenableWorker.Result.failure(), newWorker().doWork())
    }

    @Test
    fun retriesOnTransientBillingError() {
        queryError = PlayBillingUnavailableException("SERVICE_UNAVAILABLE")

        assertEquals(ListenableWorker.Result.retry(), newWorker().doWork())
    }

    @Test
    fun failsOnBillingErrorAfterMaxAttempts() {
        `when`(workerParams.runAttemptCount).thenReturn(UpdatePurchaseWork.MAX_RETRY_ATTEMPTS)
        queryError = PlayBillingUnavailableException("SERVICE_UNAVAILABLE")

        assertEquals(ListenableWorker.Result.failure(), newWorker().doWork())
    }

    @Test
    fun retriesWhenInGracePeriod() {
        `when`(inventory.isInGracePeriod).thenReturn(true)

        assertEquals(ListenableWorker.Result.retry(), newWorker().doWork())
    }

    @Test
    fun stopsRetryingGracePeriodAfterMaxAttempts() {
        `when`(workerParams.runAttemptCount).thenReturn(UpdatePurchaseWork.MAX_RETRY_ATTEMPTS)
        `when`(inventory.isInGracePeriod).thenReturn(true)

        assertEquals(ListenableWorker.Result.success(), newWorker().doWork())
    }

    @Test
    fun succeedsWhenPurchasesConfirmedAndAcknowledged() {
        val purchase = PlayPurchase(
            sku = "monthly_03",
            purchaseToken = "token-monthly_03",
            originalJson = """{"productId":"monthly_03"}""",
            signature = "signature",
            isPurchased = true,
            isAcknowledged = true,
            isAutoRenewing = true,
        )
        `when`(inventory.purchases).thenReturn(mapOf("monthly_03" to purchase))

        assertEquals(ListenableWorker.Result.success(), newWorker().doWork())
    }

    @Test
    fun succeedsWhenEmptyAndNotInGracePeriod() {
        assertEquals(ListenableWorker.Result.success(), newWorker().doWork())
    }
}
