package org.tasks.caldav

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import at.bitfire.dav4jvm.ktor.exception.HttpException
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.anyVararg
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyBlocking
import org.tasks.DatabaseTest
import org.tasks.InMemoryDataStore
import org.tasks.analytics.AnalyticsEvents.SYNC_NOT_FOUND
import org.tasks.analytics.Reporting
import org.tasks.billing.PaymentRequiredClaim
import org.tasks.billing.PaymentRequiredOutcome
import org.tasks.data.entity.CaldavAccount
import org.tasks.preferences.TasksPreferences
import java.io.IOException

class CaldavSyncErrorTest : DatabaseTest() {
    private val server = failFastServer()
    private val caldavDao = db.caldavDao()
    private val preferences = TasksPreferences(InMemoryDataStore())
    private val encryption = testEncryption()
    private val reporting = mock<Reporting>()
    private var claimOutcome: PaymentRequiredOutcome = PaymentRequiredOutcome.NotClaimed
    private var claims = 0
    private var guest = false
    private val accountData = mock<TasksAccountDataRepository> {
        onBlocking { fetchAndCache(any<TasksAccountClient>()) } doAnswer {
            TasksAccountResponse(guest = guest)
        }
        onBlocking { getAccountResponse() } doAnswer {
            TasksAccountResponse(guest = guest)
        }
    }
    private val synchronizer = synchronizer {
        claims++
        claimOutcome
    }

    private fun synchronizer(claim: PaymentRequiredClaim) = CaldavSynchronizer(
        caldavDao = caldavDao,
        dirtyDao = db.dirtyDao(),
        refreshBroadcaster = mock(),
        taskDeleter = mock(),
        reporting = reporting,
        provider = testClientProvider(preferences, encryption),
        iCal = mock(),
        principalDao = db.principalDao(),
        vtodoCache = mock(),
        accountDataRepository = accountData,
        tagMetadataSync = mock { on { isPrimary(any()) } doReturn false },
        paymentRequiredClaim = claim,
    )
    private lateinit var account: CaldavAccount

    @Before
    fun setUp() = runBlocking {
        server.start()
        account = CaldavAccount(
            uuid = "account",
            username = "user",
            password = encryption.encrypt("password"),
            url = server.url("/dav/").toString(),
        ).let { it.copy(id = caldavDao.insert(it)) }
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `a propfind the server refuses is shown but not reported`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(405))

        synchronizer.sync(account, hasPro = true)

        assertEquals("HTTP 405 - Method Not Allowed", caldavDao.getAccountByUuid("account")!!.error)
        verify(reporting, never()).reportException(any(), any())
    }

    @Test
    fun `a request the server rejects as malformed is reported`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400))

        synchronizer.sync(account, hasPro = true)

        assertEquals("HTTP 400 - Bad Request", caldavDao.getAccountByUuid("account")!!.error)
        verify(reporting).reportException(any(), any())
    }

    @Test
    fun `a forbidden request is reported with the server type and the broken precondition`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/xml; charset=utf-8")
                .setBody(
                    """<?xml version="1.0" encoding="utf-8"?>
                    <d:error xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
                        <c:supported-calendar-component/>
                    </d:error>"""
                )
        )

        synchronizer.sync(account, hasPro = true)

        val reported = argumentCaptor<Throwable>()
        verify(reporting).reportException(reported.capture(), any())
        assertEquals(
            "HTTP 403 serverType=${account.serverType} errors=supported-calendar-component",
            reported.firstValue.message,
        )
        assertTrue(reported.firstValue.cause is HttpException)
    }

    @Test
    fun `a home set the server no longer has is logged but not reported`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))

        synchronizer.sync(account, hasPro = true)

        assertEquals("HTTP 404 - Not Found", caldavDao.getAccountByUuid("account")!!.error)
        verify(reporting, never()).reportException(any(), any())
        verifyBlocking(reporting) { logEventOncePerDay(eq(SYNC_NOT_FOUND), eq("account"), anyVararg()) }
    }

    @Test
    fun `an unnamed status still names the code`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(499))

        synchronizer.sync(account, hasPro = true)

        assertEquals("HTTP 499", caldavDao.getAccountByUuid("account")!!.error)
    }

    @Test
    fun `payment and terms statuses keep driving their screens`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(402))

        synchronizer.sync(account, hasPro = true)

        assertTrue(caldavDao.getAccountByUuid("account")!!.isPaymentRequired())

        server.enqueue(MockResponse().setResponseCode(451))

        synchronizer.sync(account, hasPro = true)

        assertTrue(caldavDao.getAccountByUuid("account")!!.isTosRequired())
    }

    @Test
    fun `a 402 on Tasks_org claims the held subscription and syncs again`() = runBlocking {
        val tasks = tasksAccount()
        claimOutcome = PaymentRequiredOutcome.Claimed
        server.enqueue(MockResponse().setResponseCode(402))
        server.enqueue(MockResponse().setResponseCode(499))

        synchronizer.sync(tasks, hasPro = true)

        assertEquals(1, claims)
        assertEquals("HTTP 499", caldavDao.getAccountByUuid("tasks")!!.error)
    }

    @Test
    fun `a 402 after claiming is not claimed again in the same sync`() = runBlocking {
        val tasks = tasksAccount()
        claimOutcome = PaymentRequiredOutcome.Claimed
        server.enqueue(MockResponse().setResponseCode(402))
        server.enqueue(MockResponse().setResponseCode(402))

        synchronizer.sync(tasks, hasPro = true)

        assertEquals(1, claims)
        assertTrue(caldavDao.getAccountByUuid("tasks")!!.isPaymentRequired())
    }

    @Test
    fun `a 402 with nothing to claim is still payment required`() = runBlocking {
        val tasks = tasksAccount()
        server.enqueue(MockResponse().setResponseCode(402))

        synchronizer.sync(tasks, hasPro = true)

        assertEquals(1, claims)
        assertTrue(caldavDao.getAccountByUuid("tasks")!!.isPaymentRequired())
    }

    @Test
    fun `a 402 whose subscription funds another account names it`() = runBlocking {
        val tasks = tasksAccount()
        claimOutcome = PaymentRequiredOutcome.InUse("b**@e**.com")
        server.enqueue(MockResponse().setResponseCode(402))

        synchronizer.sync(tasks, hasPro = true)

        assertEquals(
            "${CaldavAccount.ERROR_PURCHASE_TOKEN_IN_USE}b**@e**.com",
            caldavDao.getAccountByUuid("tasks")!!.error,
        )
    }

    @Test
    fun `a guest claims the held subscription before syncing`() = runBlocking {
        val tasks = tasksAccount()
        guest = true
        claimOutcome = PaymentRequiredOutcome.Claimed
        server.enqueue(MockResponse().setResponseCode(499))

        synchronizer.sync(tasks, hasPro = true)

        assertEquals(1, claims)
        assertEquals(1, server.requestCount)
        assertEquals("HTTP 499", caldavDao.getAccountByUuid("tasks")!!.error)
        verifyBlocking(accountData) { fetchAndCache(any<TasksAccountClient>()) }
        verifyBlocking(accountData) { getAccountResponse() }
    }

    @Test
    fun `a guest whose subscription funds another account keeps syncing`() = runBlocking {
        val tasks = tasksAccount()
        guest = true
        claimOutcome = PaymentRequiredOutcome.InUse("b**@e**.com")
        server.enqueue(MockResponse().setResponseCode(499))

        synchronizer.sync(tasks, hasPro = true)

        assertEquals(1, claims)
        assertEquals(1, server.requestCount)
        assertEquals("HTTP 499", caldavDao.getAccountByUuid("tasks")!!.error)
    }

    @Test
    fun `a guest whose claim fails keeps syncing`() = runBlocking {
        val tasks = tasksAccount()
        guest = true
        val synchronizer = synchronizer { throw IOException("offline") }
        server.enqueue(MockResponse().setResponseCode(499))

        synchronizer.sync(tasks, hasPro = true)

        assertEquals(1, server.requestCount)
        assertEquals("HTTP 499", caldavDao.getAccountByUuid("tasks")!!.error)
    }

    @Test
    fun `a paid Tasks_org account does not claim`() = runBlocking {
        val tasks = tasksAccount()
        server.enqueue(MockResponse().setResponseCode(499))

        synchronizer.sync(tasks, hasPro = true)

        assertEquals(0, claims)
    }

    @Test
    fun `a 402 from another caldav server claims nothing`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(402))

        synchronizer.sync(account, hasPro = true)

        assertEquals(0, claims)
    }

    private suspend fun tasksAccount() = CaldavAccount(
        uuid = "tasks",
        username = "user",
        password = encryption.encrypt("password"),
        url = server.url("/dav/").toString(),
        accountType = CaldavAccount.TYPE_TASKS,
    ).let { it.copy(id = caldavDao.insert(it)) }
}
