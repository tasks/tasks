package org.tasks.caldav.push

import android.content.Intent
import androidx.test.rule.ServiceTestRule
import androidx.work.Configuration
import androidx.work.WorkManager
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.injection.InjectingTestCase
import org.tasks.service.TaskDeleter
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushMessage
import java.util.UUID
import javax.inject.Inject

@HiltAndroidTest
class DavPushDeviceTest : InjectingTestCase() {
    @get:Rule val serviceRule = ServiceTestRule()
    @Inject internal lateinit var store: PushStore
    @Inject lateinit var manager: DavPushManager
    @Inject lateinit var dao: CaldavDao
    @Inject lateinit var deleter: TaskDeleter

    @Test fun onlyPrivateConnectorServiceReceivesEvents() {
        val intent = Intent("org.unifiedpush.android.connector.PUSH_EVENT").setPackage(context.packageName)
        val service = context.packageManager.queryIntentServices(intent, 0).single().serviceInfo
        assertEquals(DavPushService::class.java.name, service.name)
        assertFalse(service.exported)
    }

    @Test fun optInIsEncryptedScopedAndRevocable() = runBlocking {
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, Configuration.Builder().build())
        val account = CaldavAccount(uuid = UUID.randomUUID().toString(),
            url = "https://cloud.invalid/dav/a/", username = "alice")
        val saved = account.copy(id = dao.insert(account))
        try {
            assertNull(manager.setting(saved).first())
            manager.enable(saved)
            val state = checkNotNull(manager.setting(saved).first())
            assertEquals(saved.uuid, manager.account(state.instance)?.uuid)
            assertFalse(context.noBackupFilesDir.resolve("dav-push").readText().contains(saved.uuid!!))
            assertNull(manager.setting(saved.copy(username = "bob")).first())
            manager.disable(saved)
            assertNull(manager.account(state.instance))
            manager.enable(saved)
            val replacement = checkNotNull(manager.setting(saved).first())
            assertNotEquals(state.instance, replacement.instance)
            manager.unavailable(state.instance, removed = true)
            assertEquals(replacement.instance, manager.setting(saved).first()?.instance)
            manager.disable(saved, deleting = true)
            assertNull(manager.account(replacement.instance))

            val target = Target(saved.url + "tasks/", "calendar-3", "test")
            val lease = Lease(target, "https://cloud.invalid/apps/dav_push/subscriptions/1",
                Long.MAX_VALUE, Long.MAX_VALUE)
            val a = Registration(saved.uuid!!, saved.url!!, saved.username, leases = listOf(lease))
            val b = a.copy(account = UUID.randomUUID().toString(), instance = UUID.randomUUID().toString())
            val work = WorkManager.getInstance(context)
            val xml = """<push-message xmlns="https://bitfire.at/webdav-push">
                <topic>calendar-3</topic><content-update><sync-token xmlns="DAV:">2</sync-token></content-update>
                </push-message>""".encodeToByteArray()
            try {
                store.put(a)
                store.put(b)
                val binder = serviceRule.bindService(Intent(context, DavPushService::class.java))
                val service = (binder as PushService.PushBinder).getService()
                service.onMessage(PushMessage(xml, decrypted = false), b.instance)
                repeat(20) { service.onMessage(PushMessage(xml, decrypted = true), a.instance) }
                val jobs = withTimeout(5_000) {
                    work.getWorkInfosForUniqueWorkFlow("dav-sync-${a.instance}").first { it.isNotEmpty() }
                }
                assertEquals(1, jobs.size)
                assertTrue(work.getWorkInfosForUniqueWork("dav-sync-${b.instance}").get().isEmpty())
            } finally {
                for (row in listOf(a, b)) {
                    work.cancelUniqueWork("dav-sync-${row.instance}").result.get()
                    store.remove(row.instance)
                }
            }
        } finally {
            manager.disable(saved, deleting = true)
            deleter.delete(saved)
        }
    }
}
