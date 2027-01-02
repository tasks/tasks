package org.tasks.caldav

import com.todoroo.astrid.service.Upgrade_15_13
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.tasks.DatabaseTest
import org.tasks.InMemoryDataStore
import org.tasks.analytics.Reporting
import org.tasks.billing.PaymentRequiredClaim
import org.tasks.billing.PaymentRequiredOutcome
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_SABREDAV
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.Task
import org.tasks.icalendar.VTodo
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskCleanup
import org.tasks.service.TaskDeleter

class CalendarUrlSyncTest : DatabaseTest() {
    private val server = failFastServer()
    private val caldavDao = db.caldavDao()
    private val taskDao = db.taskDao()
    private val preferences = TasksPreferences(InMemoryDataStore())
    private val encryption = testEncryption()
    private val provider = testClientProvider(preferences, encryption)
    private val reporting = mock<Reporting>()
    private val iCal = mock<iCalendar>()
    private val synchronizer = CaldavSynchronizer(
        caldavDao = caldavDao,
        dirtyDao = db.dirtyDao(),
        refreshBroadcaster = mock(),
        taskDeleter = TaskDeleter(
            deletionDao = db.deletionDao(),
            taskDao = taskDao,
            caldavDao = caldavDao,
            refreshBroadcaster = mock(),
            vtodoCache = mock(),
            tasksPreferences = preferences,
            taskCleanup = object : TaskCleanup {},
        ),
        reporting = reporting,
        provider = provider,
        iCal = iCal,
        principalDao = db.principalDao(),
        vtodoCache = mock(),
        accountDataRepository = mock(),
        tagMetadataSync = mock { onBlocking { isPrimary(any()) } doReturn false },
        paymentRequiredClaim = PaymentRequiredClaim { PaymentRequiredOutcome.NotClaimed },
    )
    private lateinit var account: CaldavAccount

    @Before
    fun setUp() = runBlocking {
        server.start()
        account = CaldavAccount(
            uuid = "account",
            username = "user",
            password = encryption.encrypt("password"),
            url = server.url(HOME_SET).toString(),
        ).let { it.copy(id = caldavDao.insert(it)) }
    }

    @After
    fun tearDown() = server.shutdown()

    private fun enqueueCalendars(vararg hrefs: String) = server.enqueue(multiStatus(multistatus(*hrefs)))

    private fun enqueueCalendars(vararg hrefs: String, componentSet: String?) =
        server.enqueue(multiStatus(multistatus(*hrefs, componentSet = componentSet)))

    private suspend fun insertSyncedTask(calendar: CaldavCalendar): Long {
        val task = Task(title = "task")
        taskDao.createNew(task)
        caldavDao.insertOrUpdateAndMarkSynced(
            CaldavTask(task = task.id, calendar = calendar.uuid, remoteId = "task", etag = "etag")
        )
        return task.id
    }

    @Test
    fun `list stored by okhttp survives the first sync after upgrading`() = runBlocking {
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/",
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars("$HOME_SET$LIST/")

        Upgrade_15_13(caldavDao).canonicalizeUrls()
        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(listOf("calendar"), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
        assertNotNull(taskDao.fetch(task))
        assertNotNull(caldavDao.getTask(task))
    }

    @Test
    fun `list survives a sync when the server reports absolute hrefs`() = runBlocking {
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/".canonicalUrl(),
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars("${server.url(HOME_SET)}$LIST/")

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(listOf("calendar"), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
        assertNotNull(taskDao.fetch(task))
        assertNotNull(caldavDao.getTask(task))
    }

    @Test
    fun `list survives a sync when the server reports hrefs with a differently cased host`() = runBlocking {
        val account = account.copy(url = "http://localhost:${server.port}$HOME_SET").also { caldavDao.update(it) }
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/".canonicalUrl(),
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars("http://LOCALHOST:${server.port}$HOME_SET$LIST/")

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(listOf("calendar"), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
        assertNotNull(taskDao.fetch(task))
        assertNotNull(caldavDao.getTask(task))
    }

    @Test
    fun `list missing from the listing is kept and recanonicalized when the server resolves it`() = runBlocking {
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST",
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars("$HOME_SET$LIST/")
        server.enqueue(multiStatus(collection("$HOME_SET$LIST/")))

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        val stored = caldavDao.getCalendarsByAccount(account.uuid!!).single()
        assertEquals("calendar", stored.uuid)
        assertEquals("${account.url}$LIST/".canonicalUrl(), stored.url)
        assertNotNull(taskDao.fetch(task))
        assertNotNull(caldavDao.getTask(task))
    }

    @Test
    fun `list missing from the listing is not duplicated when the server resolves it with a non-canonical href`() = runBlocking {
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST",
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars("$HOME_SET$LIST/")
        server.enqueue(multiStatus(collection("http://LOCALHOST:${server.port}$HOME_SET$LIST/")))
        server.enqueue(multiStatus(etags()))

        synchronizer.sync(account, hasPro = true)

        val stored = caldavDao.getCalendarsByAccount(account.uuid!!)
        assertEquals(listOf("calendar"), stored.map { it.uuid })
        assertEquals("${account.url}$LIST/".canonicalUrl(), stored.single().url)
        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertNotNull(taskDao.fetch(task))
        assertNotNull(caldavDao.getTask(task))
    }

    @Test
    fun `server type is sniffed from a propfind that redirected to another host`() = runBlocking {
        val redirected = failFastServer()
        redirected.start()
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .setHeader("Location", redirected.url(HOME_SET).toString())
            )
            redirected.enqueue(multiStatus(multistatus()).setHeader("x-sabre-version", "4.4.0"))

            synchronizer.sync(account, hasPro = true)

            assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
            assertEquals(SERVER_SABREDAV, caldavDao.getAccountByUuid(account.uuid!!)!!.serverType)
        } finally {
            redirected.shutdown()
        }
    }

    @Test
    fun `an unparseable task does not abort the rest of the calendar sync`() = runBlocking {
        CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/".canonicalUrl(),
            ctag = "stale",
        ).also { caldavDao.insert(it) }
        enqueueCalendars("$HOME_SET$LIST/")
        server.enqueue(multiStatus(etags("a.ics", "b.ics")))
        server.enqueue(multiStatus(calendarData("a.ics" to TWO_VTODOS, "b.ics" to ONE_VTODO)))

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        verify(iCal, times(1)).fromVtodo(
            any<CaldavAccount>(),
            any<CaldavCalendar>(),
            anyOrNull<CaldavTask>(),
            any<VTodo>(),
            anyOrNull<String>(),
            eq("b.ics"),
            eq("etag-b.ics"),
        )
        verify(reporting, never()).reportException(any(), any())
        assertEquals(CTAG, caldavDao.getCalendarByUuid("calendar")!!.ctag)
    }

    @Test
    fun `a task whose etag the server omits from the multiget is saved`() = runBlocking {
        CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/".canonicalUrl(),
            ctag = "stale",
        ).also { caldavDao.insert(it) }
        enqueueCalendars("$HOME_SET$LIST/")
        server.enqueue(multiStatus(etags("a.ics")))
        server.enqueue(multiStatus(calendarData("a.ics" to ONE_VTODO, etags = false)))

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        verify(iCal, times(1)).fromVtodo(
            any<CaldavAccount>(),
            any<CaldavCalendar>(),
            anyOrNull<CaldavTask>(),
            any<VTodo>(),
            anyOrNull<String>(),
            eq("a.ics"),
            eq("etag-a.ics"),
        )
        verify(reporting, never()).reportException(any(), any())
        assertEquals(CTAG, caldavDao.getCalendarByUuid("calendar")!!.ctag)
    }

    @Test
    fun `multiget sends task hrefs in the form the server reported them`() = runBlocking {
        val canonicalUrl = "${account.url}$LIST/".canonicalUrl()
        CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = canonicalUrl,
            ctag = "stale",
        ).also { caldavDao.insert(it) }
        enqueueCalendars("$HOME_SET$LIST/")
        server.enqueue(multiStatus(etags("a.ics")))
        server.enqueue(multiStatus(calendarData("a.ics" to ONE_VTODO)))

        synchronizer.sync(account, hasPro = true)

        server.takeRequest()
        val calendarQuery = server.takeRequest()
        val multiget = server.takeRequest().body.readUtf8()
        assertEquals("$HOME_SET$LIST/", calendarQuery.path)
        assertTrue(multiget.contains("<href>$HOME_SET$LIST/a.ics</href>"))
        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(listOf("calendar"), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
        assertEquals(canonicalUrl, caldavDao.getCalendarByUuid("calendar")!!.url)
        verify(iCal, times(1)).fromVtodo(
            any<CaldavAccount>(),
            any<CaldavCalendar>(),
            anyOrNull<CaldavTask>(),
            any<VTodo>(),
            anyOrNull<String>(),
            eq("a.ics"),
            eq("etag-a.ics"),
        )
    }

    @Test
    fun `a task the server reports as gone in the multiget does not abort the rest of the calendar sync`() =
        runBlocking {
            CaldavCalendar(
                account = account.uuid,
                uuid = "calendar",
                url = "${account.url}$LIST/".canonicalUrl(),
                ctag = "stale",
            ).also { caldavDao.insert(it) }
            enqueueCalendars("$HOME_SET$LIST/")
            server.enqueue(multiStatus(etags("a.ics", "b.ics")))
            server.enqueue(
                multiStatus(
                    multistatusOf(
                        notFoundResponse("$HOME_SET$LIST/a.ics"),
                        calendarDataResponse("b.ics", ONE_VTODO),
                    )
                )
            )

            synchronizer.sync(account, hasPro = true)

            assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
            verify(iCal, times(1)).fromVtodo(
                any<CaldavAccount>(),
                any<CaldavCalendar>(),
                anyOrNull<CaldavTask>(),
                any<VTodo>(),
                anyOrNull<String>(),
                eq("b.ics"),
                eq("etag-b.ics"),
            )
            verify(reporting).reportException(any(), any())
            assertEquals(CTAG, caldavDao.getCalendarByUuid("calendar")!!.ctag)
        }

    @Test
    fun `a task the server returns without calendar data does not abort the rest of the calendar sync`() =
        runBlocking {
            CaldavCalendar(
                account = account.uuid,
                uuid = "calendar",
                url = "${account.url}$LIST/".canonicalUrl(),
                ctag = "stale",
            ).also { caldavDao.insert(it) }
            enqueueCalendars("$HOME_SET$LIST/")
            server.enqueue(multiStatus(etags("a.ics", "b.ics")))
            server.enqueue(multiStatus(calendarData("a.ics" to "", "b.ics" to ONE_VTODO)))

            synchronizer.sync(account, hasPro = true)

            assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
            verify(iCal, times(1)).fromVtodo(
                any<CaldavAccount>(),
                any<CaldavCalendar>(),
                anyOrNull<CaldavTask>(),
                any<VTodo>(),
                anyOrNull<String>(),
                eq("b.ics"),
                eq("etag-b.ics"),
            )
            verify(reporting).reportException(any(), any())
            assertEquals(CTAG, caldavDao.getCalendarByUuid("calendar")!!.ctag)
        }

    @Test
    fun `push discovery is opt in and needs no second request on an unsupported server`() = runBlocking {
        enqueueCalendars()
        synchronizer.sync(account, hasPro = true)
        assertFalse(server.takeRequest().body.readUtf8().contains(PUSH_NAMESPACE))

        enqueueCalendars()
        val result = synchronizer.sync(account, hasPro = true, discoverPush = true)
        assertTrue(result != null && result.isEmpty())
        val request = server.takeRequest().body.readUtf8()
        assertTrue(request.contains("transports") && request.contains("topic"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `rejected optional push properties do not break normal sync`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400))
        enqueueCalendars()
        assertNotNull(synchronizer.sync(account, hasPro = true, discoverPush = true))
        assertTrue(server.takeRequest().body.readUtf8().contains(PUSH_NAMESPACE))
        assertFalse(server.takeRequest().body.readUtf8().contains(PUSH_NAMESPACE))
        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
    }

    @Test
    fun `failed discovery does not look like removal of every subscription`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        assertNull(synchronizer.sync(account, hasPro = true, discoverPush = true))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `list without a supported-calendar-component-set is not synced`() = runBlocking {
        enqueueCalendars("$HOME_SET$LIST/", componentSet = null)

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(emptyList<String>(), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
    }

    @Test
    fun `list that only supports events is not synced`() = runBlocking {
        enqueueCalendars("$HOME_SET$LIST/", componentSet = VEVENT_COMPONENT_SET)

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(emptyList<String>(), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
    }

    @Test
    fun `list the server reports as gone is deleted`() = runBlocking {
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/".canonicalUrl(),
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars()
        server.enqueue(MockResponse().setResponseCode(404))

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(emptyList<String>(), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
        assertNull(taskDao.fetch(task))
    }

    @Test
    fun `list the server reports as gone inside a multistatus is deleted`() = runBlocking {
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/".canonicalUrl(),
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars()
        server.enqueue(multiStatus(notFound("$HOME_SET$LIST/")))

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(emptyList<String>(), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
        assertNull(taskDao.fetch(task))
    }

    @Test
    fun `list the server no longer shares with us is deleted`() = runBlocking {
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/".canonicalUrl(),
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars()
        server.enqueue(MockResponse().setResponseCode(403))

        synchronizer.sync(account, hasPro = true)

        assertFalse(caldavDao.getAccountByUuid(account.uuid!!)!!.hasError)
        assertEquals(emptyList<String>(), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
        assertNull(taskDao.fetch(task))
    }

    @Test
    fun `list is kept when the server can't confirm it is gone`() = runBlocking {
        val calendar = CaldavCalendar(
            account = account.uuid,
            uuid = "calendar",
            url = "${account.url}$LIST/".canonicalUrl(),
            ctag = CTAG,
        ).also { caldavDao.insert(it) }
        val task = insertSyncedTask(calendar)
        enqueueCalendars()
        server.enqueue(MockResponse().setResponseCode(500))

        synchronizer.sync(account, hasPro = true)

        assertEquals(listOf("calendar"), caldavDao.getCalendarsByAccount(account.uuid!!).map { it.uuid })
        assertNotNull(taskDao.fetch(task))
        assertNotNull(caldavDao.getTask(task))
    }

    @Test
    fun `sync reports an unparseable url instead of crashing`() = runBlocking {
        val account = account.copy(url = "https://example.com:port/").also { caldavDao.update(it) }

        synchronizer.sync(account, hasPro = true)

        assertEquals("Invalid URL: https://example.com:port/", caldavDao.getAccountByUuid(account.uuid!!)!!.error)
        verify(reporting, never()).reportException(any(), any())
    }

    @Test
    fun `list created by makeCollection matches the href the server reports`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201))
        provider.forAccount(account).use { client ->
            val created = client.makeCollection("Created", 0, null)

            enqueueCalendars(server.takeRequest().path!!)

            assertEquals(created, client.calendars().single().href.toString())
            assertEquals(created, created.canonicalUrl())
        }
    }

    @Test
    fun `home set is stored in the same form as the hrefs it yields`() = runBlocking {
        server.enqueue(multiStatus(homeSet(HOME_SET)))
        server.enqueue(multiStatus(homeSet(HOME_SET)))

        val homeSet = provider.forUrl(server.url("/").toString(), "user", "password").use { it.homeSet() }

        assertEquals("${server.url("/")}dav/calendars/user/foo@example.com/", homeSet)
    }

    companion object {
        private const val PUSH_NAMESPACE = "https://bitfire.at/webdav-push"
        private const val HOME_SET = "/dav/calendars/user/foo%40example.com/"
        private const val LIST = "1be1b8c8-9c2b-4b3f-9a9a-000000000000"
        private const val CTAG = "ctag-1"

        private fun multistatus(vararg hrefs: String, componentSet: String? = VTODO_COMPONENT_SET) = """
            <?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/">
                <d:response>
                    <d:href>$HOME_SET</d:href>
                    <d:propstat>
                        <d:prop><d:resourcetype><d:collection /></d:resourcetype></d:prop>
                        <d:status>HTTP/1.1 200 OK</d:status>
                    </d:propstat>
                </d:response>
                ${hrefs.joinToString("") { calendar(it, componentSet) }}
            </d:multistatus>
        """.trimIndent()

        private const val VTODO_COMPONENT_SET =
            "<cal:supported-calendar-component-set><cal:comp name=\"VTODO\" /></cal:supported-calendar-component-set>"

        private const val VEVENT_COMPONENT_SET =
            "<cal:supported-calendar-component-set><cal:comp name=\"VEVENT\" /></cal:supported-calendar-component-set>"

        private fun calendar(href: String, componentSet: String? = VTODO_COMPONENT_SET) = """
            <d:response>
                <d:href>$href</d:href>
                <d:propstat>
                    <d:prop>
                        <d:resourcetype><d:collection /><cal:calendar /></d:resourcetype>
                        <d:displayname>List</d:displayname>
                        ${componentSet ?: ""}
                        <cs:getctag>$CTAG</cs:getctag>
                    </d:prop>
                    <d:status>HTTP/1.1 200 OK</d:status>
                </d:propstat>
            </d:response>
        """

        private const val ONE_VTODO =
            "BEGIN:VCALENDAR\nVERSION:2.0\nPRODID:-//E//EN\nBEGIN:VTODO\nUID:b\nSUMMARY:B\nEND:VTODO\nEND:VCALENDAR"

        private const val TWO_VTODOS =
            "BEGIN:VCALENDAR\nVERSION:2.0\nPRODID:-//E//EN\nBEGIN:VTODO\nUID:a\nSUMMARY:A\nEND:VTODO\n" +
                    "BEGIN:VTODO\nUID:a\nRECURRENCE-ID:20260308T090000Z\nSUMMARY:A2\nEND:VTODO\nEND:VCALENDAR"

        private fun etags(vararg names: String) = """
            <?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:">
                ${names.joinToString("") { """
                    <d:response>
                        <d:href>$HOME_SET$LIST/$it</d:href>
                        <d:propstat>
                            <d:prop><d:getetag>"etag-$it"</d:getetag></d:prop>
                            <d:status>HTTP/1.1 200 OK</d:status>
                        </d:propstat>
                    </d:response>
                """ }}
            </d:multistatus>
        """.trimIndent()

        private fun multistatusOf(vararg responses: String) = """
            <?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav">
                ${responses.joinToString("")}
            </d:multistatus>
        """.trimIndent()

        private fun calendarData(vararg items: Pair<String, String>, etags: Boolean = true) =
            multistatusOf(*items.map { (name, data) -> calendarDataResponse(name, data, etags) }.toTypedArray())

        private fun calendarDataResponse(name: String, data: String, etag: Boolean = true) = """
            <d:response>
                <d:href>$HOME_SET$LIST/$name</d:href>
                <d:propstat>
                    <d:prop>
                        ${if (etag) """<d:getetag>"etag-$name"</d:getetag>""" else ""}
                        <cal:calendar-data>${data.replace("\n", "&#13;&#10;")}</cal:calendar-data>
                    </d:prop>
                    <d:status>HTTP/1.1 200 OK</d:status>
                </d:propstat>
            </d:response>
        """

        private fun notFound(href: String) = multistatusOf(notFoundResponse(href))

        private fun notFoundResponse(href: String) = """
            <d:response>
                <d:href>$href</d:href>
                <d:status>HTTP/1.1 404 Not Found</d:status>
            </d:response>
        """

        private fun collection(href: String) = """
            <?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/">
                ${calendar(href)}
            </d:multistatus>
        """.trimIndent()

        private fun homeSet(href: String) = """
            <?xml version="1.0"?>
            <d:multistatus xmlns:d="DAV:" xmlns:cal="urn:ietf:params:xml:ns:caldav">
                <d:response>
                    <d:href>/</d:href>
                    <d:propstat>
                        <d:prop>
                            <d:current-user-principal><d:href>/</d:href></d:current-user-principal>
                            <cal:calendar-home-set><d:href>$href</d:href></cal:calendar-home-set>
                        </d:prop>
                        <d:status>HTTP/1.1 200 OK</d:status>
                    </d:propstat>
                </d:response>
            </d:multistatus>
        """.trimIndent()

        init {
            CaldavClient.registerFactories()
        }
    }
}
