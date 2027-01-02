package org.tasks.caldav

import at.bitfire.dav4jvm.Property
import at.bitfire.dav4jvm.ktor.DavCalendar
import at.bitfire.dav4jvm.ktor.DavCalendar.Companion.MIME_ICALENDAR
import at.bitfire.dav4jvm.ktor.DavResource
import at.bitfire.dav4jvm.ktor.Response
import at.bitfire.dav4jvm.ktor.exception.DavException
import at.bitfire.dav4jvm.ktor.exception.HttpException
import at.bitfire.dav4jvm.ktor.exception.ServiceUnavailableException
import at.bitfire.dav4jvm.ktor.exception.UnauthorizedException
import at.bitfire.dav4jvm.property.caldav.CalendarColor
import at.bitfire.dav4jvm.property.caldav.CalendarData
import at.bitfire.dav4jvm.property.webdav.CurrentUserPrincipal
import at.bitfire.dav4jvm.property.webdav.CurrentUserPrivilegeSet
import at.bitfire.dav4jvm.property.caldav.GetCTag
import at.bitfire.dav4jvm.property.webdav.DisplayName
import at.bitfire.dav4jvm.property.webdav.GetETag
import at.bitfire.dav4jvm.property.webdav.GetETag.Companion.fromHttpResponse
import at.bitfire.dav4jvm.property.webdav.SyncToken
import jakarta.inject.Inject
import org.tasks.resources.getString
import org.tasks.service.TaskDeleter
import org.tasks.data.dao.DirtyDao
import io.ktor.client.HttpClient
import io.ktor.http.Headers
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import io.ktor.http.content.ByteArrayContent
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.password_required
import tasks.kmp.generated.resources.subscription_required
import org.tasks.analytics.AnalyticsEvents.INITIAL_SYNC_COMPLETE
import org.tasks.analytics.AnalyticsEvents.PARAM_SERVER_TYPE
import org.tasks.analytics.AnalyticsEvents.PARAM_TASK_COUNT
import org.tasks.analytics.AnalyticsEvents.PARAM_TYPE
import org.tasks.analytics.AnalyticsEvents.SYNC_NOT_FOUND
import org.tasks.analytics.AnalyticsEvents.SYNC_UNKNOWN_ACCESS
import org.tasks.analytics.Constants
import org.tasks.analytics.Reporting
import org.tasks.analytics.serverTypeName
import org.tasks.billing.PaymentRequiredClaim
import org.tasks.billing.PaymentRequiredOutcome
import org.tasks.time.DateTimeUtils2.currentTimeMillis
import org.tasks.broadcast.RefreshBroadcaster
import org.tasks.caldav.iCalendar.Companion.fromVtodo
import org.tasks.caldav.metadata.TagMetadataSync
import org.tasks.caldav.property.CalendarIcon
import org.tasks.caldav.property.Invite
import org.tasks.caldav.property.OCAccess
import org.tasks.caldav.property.OCInvite
import org.tasks.caldav.property.OCOwnerPrincipal
import org.tasks.caldav.property.OCUser
import org.tasks.caldav.property.ShareAccess
import org.tasks.caldav.property.ShareAccess.Companion.NOT_SHARED
import org.tasks.caldav.property.ShareAccess.Companion.NO_ACCESS
import org.tasks.caldav.property.ShareAccess.Companion.READ
import org.tasks.caldav.property.ShareAccess.Companion.READ_WRITE
import org.tasks.caldav.property.ShareAccess.Companion.SHARED_OWNER
import org.tasks.caldav.property.Sharee
import org.tasks.data.UUIDHelper
import org.tasks.data.dao.CaldavDao
import org.tasks.data.dao.PrincipalDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.data.entity.CaldavAccount.Companion.ERROR_PURCHASE_TOKEN_IN_USE
import org.tasks.data.entity.CaldavAccount.Companion.ERROR_UNAUTHORIZED
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_NEXTCLOUD
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_OPEN_XCHANGE
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_OWNCLOUD
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_SABREDAV
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_TASKS
import org.tasks.data.entity.CaldavAccount.Companion.SERVER_UNKNOWN
import org.tasks.data.entity.CaldavCalendar
import org.tasks.data.entity.CaldavCalendar.Companion.ACCESS_OWNER
import org.tasks.data.entity.CaldavCalendar.Companion.ACCESS_READ_ONLY
import org.tasks.data.entity.CaldavCalendar.Companion.ACCESS_READ_WRITE
import org.tasks.data.entity.CaldavCalendar.Companion.ACCESS_UNKNOWN
import org.tasks.data.entity.CaldavCalendar.Companion.INVITE_ACCEPTED
import org.tasks.data.entity.CaldavCalendar.Companion.INVITE_DECLINED
import org.tasks.data.entity.CaldavCalendar.Companion.INVITE_INVALID
import org.tasks.data.entity.CaldavCalendar.Companion.INVITE_NO_RESPONSE
import org.tasks.data.entity.CaldavCalendar.Companion.INVITE_UNKNOWN
import org.tasks.data.entity.CaldavTask
import org.tasks.data.entity.PrincipalAccess
import org.tasks.data.entity.Task
import org.tasks.http.NetworkException
import org.tasks.http.httpStatusMessage
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException

private const val TAG = "CaldavSync"

private class HomeSetNotFound(val notFound: HttpException) : Exception(notFound)

class CaldavSynchronizer @Inject constructor(
    private val caldavDao: CaldavDao,
    private val dirtyDao: DirtyDao,
    private val refreshBroadcaster: RefreshBroadcaster,
    private val taskDeleter: TaskDeleter,
    private val reporting: Reporting,
    private val provider: CaldavClientProvider,
    private val iCal: iCalendar,
    private val principalDao: PrincipalDao,
    private val vtodoCache: VtodoCache,
    private val accountDataRepository: TasksAccountDataRepository,
    private val tagMetadataSync: TagMetadataSync,
    private val paymentRequiredClaim: PaymentRequiredClaim,
) {
    suspend fun sync(account: CaldavAccount, hasPro: Boolean) {
        sync(account, hasPro, discoverPush = false)
    }

    /** Return discovery results only after a successful pass. */
    suspend fun sync(account: CaldavAccount, hasPro: Boolean, discoverPush: Boolean): List<Response>? {
        Logger.d(TAG) { "Synchronizing $account" }
        if (!hasPro && !account.isTasksOrg) {
            setError(account, getString(Res.string.subscription_required))
            return null
        }
        if (account.password.isNullOrBlank()) {
            setError(account, if (account.isTasksOrg) {
                ERROR_UNAUTHORIZED
            } else {
                getString(Res.string.password_required)
            })
            return null
        }
        try {
            val resources = synchronizeOrClaim(account, discoverPush)
            if (account.lastSync == 0L) logInitialSync(account)
            account.lastSync = currentTimeMillis()
            setError(account, "")
            return resources
        } catch (e: PurchaseTokenInUseException) {
            setError(account, "${ERROR_PURCHASE_TOKEN_IN_USE}${e.existingAccount}")
        } catch (e: IOException) {
            setError(account, e)
        } catch (e: UnauthorizedException) {
            setError(account, e)
        } catch (e: ServiceUnavailableException) {
            setError(account, e)
        } catch (e: NetworkException) {
            setError(account, e)
        } catch (e: HomeSetNotFound) {
            reporting.logEventOncePerDay(
                event = SYNC_NOT_FOUND,
                dedupeBy = account.uuid!!,
                PARAM_TYPE to account.serverType,
            )
            Logger.e(e.notFound) { "$account: ${e.notFound.message}" }
            setError(account, e.notFound.displayMessage)
        } catch (e: HttpException) {
            when(e.statusCode) {
                402, 405, 451, in 500..599 -> {}
                else -> { reporting.reportException(CaldavHttpError(account.serverType, e)) }
            }
            Logger.e(e) { "$account: ${e.message}" }
            setError(account, e.displayMessage)
        } catch (e: Exception) {
            setError(account, e)
            if (!e.isTlsSetupFailure()) {
                reporting.reportException(e)
            }
        }
        return null
    }

    private suspend fun logInitialSync(account: CaldavAccount) {
        val taskCount = caldavDao.getTaskCountForAccount(account.uuid!!)
        val syncType = if (account.isTasksOrg) Constants.SYNC_TYPE_TASKS_ORG else Constants.SYNC_TYPE_CALDAV
        reporting.logEvent(
            INITIAL_SYNC_COMPLETE,
            PARAM_TYPE to syncType,
            PARAM_SERVER_TYPE to account.serverTypeName,
            PARAM_TASK_COUNT to taskCount
        )
    }

    private suspend fun synchronizeOrClaim(account: CaldavAccount, discoverPush: Boolean): List<Response> {
        return try {
            synchronize(account, discoverPush)
        } catch (e: HttpException) {
            if (e.statusCode != 402 || !account.isTasksOrg) {
                throw e
            }
            when (val claim = claim()) {
                PaymentRequiredOutcome.Claimed -> {
                    Logger.i(TAG) { "Claimed the held subscription after a 402, syncing again" }
                    synchronize(account, discoverPush)
                }
                is PaymentRequiredOutcome.InUse -> throw PurchaseTokenInUseException(claim.existingAccount)
                PaymentRequiredOutcome.NotClaimed -> throw e
            }
        }
    }

    private suspend fun synchronize(account: CaldavAccount, discoverPush: Boolean) = provider.forAccount(account).use { caldavClient ->
        // Check guest status for Tasks.org accounts
        val isGuest = if (caldavClient is TasksClient) {
            isGuest(caldavClient) && when (val claim = claim()) {
                PaymentRequiredOutcome.Claimed -> {
                    Logger.i(TAG) { "Claimed the held subscription for a guest" }
                    accountDataRepository.getAccountResponse()?.guest ?: false
                }
                is PaymentRequiredOutcome.InUse -> {
                    Logger.i(TAG) { "The held subscription funds ${claim.existingAccount}, syncing as a guest" }
                    true
                }
                PaymentRequiredOutcome.NotClaimed -> true
            }
        } else false

        val resources = listCalendars(account, caldavClient, discoverPush)
        val urls = resources.map { it.href.canonical().toString() }.toHashSet()
        for (calendar in caldavDao.findDeletedCalendars(account.uuid!!, ArrayList(urls))) {
            if (isDeletedRemotely(caldavClient, calendar)) {
                taskDeleter.delete(calendar)
            }
        }
        val metadataPulled = if (tagMetadataSync.isPrimary(account)) {
            tagMetadataSync.pullMetadata(account, caldavClient)
        } else {
            null
        }
        syncCalendars(account, resources, caldavClient, isGuest)
        if (metadataPulled != null &&
            tagMetadataSync.pushAndReap(account, caldavClient, metadataPulled)
        ) {
            refreshBroadcaster.broadcastRefresh()
        }
        resources
    }

    private suspend fun listCalendars(
        account: CaldavAccount,
        caldavClient: CaldavClient,
        discoverPush: Boolean,
    ): List<Response> {
        var serverType = account.serverType
        val resources = try {
            caldavClient.calendars(discoverPush) { headers ->
                if (serverType == SERVER_UNKNOWN) {
                    serverType = getServerType(account, headers)
                }
            }
        } catch (e: HttpException) {
            // Some servers reject unknown properties. Preserve the normal sync path.
            if (discoverPush && e.statusCode in listOf(400, 403, 422, 501)) {
                caldavClient.calendars()
            } else {
                throw if (e.statusCode == 404) HomeSetNotFound(e) else e
            }
        }
        if (serverType != account.serverType) {
            account.serverType = serverType
            caldavDao.update(account)
        }
        return resources
    }

    private suspend fun syncCalendars(
        account: CaldavAccount,
        resources: List<Response>,
        caldavClient: CaldavClient,
        isGuest: Boolean,
    ) {
        for (resource in resources) {
            val url = resource.href.canonical().toString()
            var calendar = caldavDao.getCalendarByUrl(account.uuid!!, url)
            val remoteName = resource[DisplayName::class]!!.displayName
            val color = resource[CalendarColor::class]?.color ?: 0
            val rawAccess = resource.accessLevel
            val guestOwned = isGuest && rawAccess == ACCESS_OWNER
            val access = if (guestOwned) ACCESS_READ_ONLY else rawAccess
            val icon = resource[CalendarIcon::class]?.icon?.takeIf { it.isNotBlank() }

            if (rawAccess == ACCESS_UNKNOWN) {
                reporting.logEvent(
                    SYNC_UNKNOWN_ACCESS,
                    PARAM_TYPE to
                            (resource[ShareAccess::class]?.access?.toString() ?: "???")
                )
            }
            if (calendar == null) {
                calendar = CaldavCalendar(
                    name = remoteName,
                    account = account.uuid,
                    url = url,
                    uuid = UUIDHelper.newUUID(),
                    color = color,
                    access = access,
                    icon = icon,
                )
                caldavDao.insert(calendar)
            } else if (calendar.name != remoteName
                || calendar.color != color
                || calendar.access != access
                || (icon != null && calendar.icon != icon)
            ) {
                calendar = calendar.copy(
                    color = color,
                    name = remoteName,
                    access = access,
                    icon = icon ?: calendar.icon,
                )
                caldavDao.update(calendar)
                refreshBroadcaster.broadcastRefresh()
            }
            resource
                .principals(account, calendar)
                .let { principalDao.deleteRemoved(calendar.id, it.map(PrincipalAccess::id)) }
            fetchChanges(account, calendar, resource, caldavClient.httpClient)
            when {
                guestOwned -> pushLocalChanges(
                    account, calendar, caldavClient.httpClient, resource.href,
                    deleteOnly = true
                )
                calendar.access != ACCESS_READ_ONLY -> pushLocalChanges(
                    account, calendar, caldavClient.httpClient, resource.href
                )
            }
        }
    }

    private suspend fun isGuest(client: TasksClient): Boolean = try {
        accountDataRepository.fetchAndCache(client)?.guest ?: false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.e(e) { "Failed to fetch account data" }
        accountDataRepository.getAccountResponse()?.guest ?: false
    }

    private suspend fun claim(): PaymentRequiredOutcome = try {
        paymentRequiredClaim.claimForPaymentRequired()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.e(TAG, e) { "Failed to claim the held subscription" }
        PaymentRequiredOutcome.NotClaimed
    }

    private suspend fun isDeletedRemotely(client: CaldavClient, calendar: CaldavCalendar): Boolean {
        val url = calendar.url?.takeIf { it.isNotBlank() } ?: return true
        return try {
            val response = client.calendar(url.toCaldavUrl())
            if (response?.status?.value in GONE_STATUSES) {
                Logger.d(TAG) { "${calendar.uuid} is gone (${response?.status})" }
                return true
            }
            if (response?.isSuccess() != true) {
                Logger.w(TAG) { "Failed to verify ${calendar.uuid} (${response?.status})" }
                return false
            }
            val href = response.href.canonical().toString()
            if (href != calendar.url) {
                if (caldavDao.getCalendarByUrl(calendar.account!!, href) == null) {
                    Logger.d(TAG) { "Recanonicalizing ${calendar.uuid}" }
                    caldavDao.update(calendar.copy(url = href))
                } else {
                    Logger.w(TAG) { "$href is already tracked, leaving ${calendar.uuid} alone" }
                }
            }
            false
        } catch (e: HttpException) {
            val gone = e.statusCode in GONE_STATUSES
            if (!gone) {
                Logger.w(e, tag = TAG) { "Failed to verify ${calendar.uuid}" }
            }
            gone
        } catch (e: Exception) {
            Logger.w(e, tag = TAG) { "Failed to verify ${calendar.uuid}" }
            false
        }
    }

    private fun getServerType(account: CaldavAccount, headers: Headers): Int {
        val dav = headers.getAll("DAV")?.joinToString(",")
        return when {
            account.isTasksOrg -> SERVER_TASKS
            dav?.contains("oc-resource-sharing") == true ->
                if (dav.contains("nextcloud-") || dav.contains("nc-"))
                    SERVER_NEXTCLOUD
                else
                    SERVER_OWNCLOUD
            headers["x-sabre-version"]?.isNotBlank() == true -> SERVER_SABREDAV
            headers["server"] == "Openexchange WebDAV" -> SERVER_OPEN_XCHANGE
            else -> SERVER_UNKNOWN
        }
    }

    private suspend fun setError(account: CaldavAccount, throwable: Throwable) {
        Logger.e(throwable) { "$account: ${throwable.message}" }
        setError(account, throwable.message)
    }

    private suspend fun setError(account: CaldavAccount, message: String?) {
        if (!message.isNullOrBlank()) {
            Logger.e(TAG) { "$account: $message" }
        }
        account.error = message
        caldavDao.update(account)
        refreshBroadcaster.broadcastRefresh()
        if (!message.isNullOrBlank()) {
            Logger.e(TAG) { message.orEmpty() }
        }
    }

    private suspend fun fetchChanges(
        account: CaldavAccount,
        caldavCalendar: CaldavCalendar,
        resource: Response,
        httpClient: HttpClient
    ) {
        val httpUrl = resource.href
        val remoteCtag = resource.ctag
        if (caldavCalendar.ctag?.equals(remoteCtag) == true) {
            Logger.d(TAG) { "up to date: $caldavCalendar" }
            return
        }
        Logger.d(TAG) { "updating $caldavCalendar" }
        val davCalendar = DavCalendar(httpClient, httpUrl)
        val members = davCalendar.calendarQuery("VTODO", null, null).members()
        val changed = members.filter { vCard: Response ->
            val eTag = vCard[GetETag::class]?.eTag
            if (eTag.isNullOrBlank()) {
                Logger.w(TAG) { "Skipping ${vCard.href}, no etag in the calendar-query response" }
                return@filter false
            }
            eTag != caldavDao.getTask(caldavCalendar.uuid!!, vCard.hrefName())?.etag
        }
        Logger.d(TAG) {
            "calendar-query returned ${members.size} member(s), ${changed.size} changed"
        }
        val unusable = mutableListOf<Url>()
        for (items in changed.chunked(30)) {
            val urls = items.map { it.href }
            val queriedETags = items.associate { it.hrefName() to it[GetETag::class]?.eTag }
            val responses = davCalendar.multiget(urls).members()
            Logger.d(TAG) { "MULTI $urls" }
            for (vCard in responses) {
                val url = vCard.href
                val fileName = vCard.hrefName()
                if (!vCard.isSuccess()) {
                    Logger.e(TAG) { "Skipping $url (${vCard.status})" }
                    unusable += url
                    continue
                }
                val eTag = vCard[GetETag::class]?.eTag?.takeIf { it.isNotBlank() }
                    ?: queriedETags[fileName]
                if (eTag.isNullOrBlank()) {
                    Logger.e(TAG) { "Received CalDAV GET response without ETag for $url" }
                    unusable += url
                    continue
                }
                val vtodo = vCard[CalendarData::class]?.iCalendar
                if (vtodo.isNullOrBlank()) {
                    Logger.e(TAG) { "Received CalDAV GET response without CalendarData for $url" }
                    unusable += url
                    continue
                }
                val remote = fromVtodo(vtodo)
                if (remote == null) {
                    Logger.e(TAG) { "Invalid VCALENDAR: $fileName" }
                    continue
                }
                val caldavTask = caldavDao.getTask(caldavCalendar.uuid!!, fileName)
                iCal.fromVtodo(account, caldavCalendar, caldavTask, remote, vtodo, fileName, eTag)
            }
        }
        if (unusable.isNotEmpty()) {
            reporting.reportException(
                DavException("Unusable multiget responses for ${unusable.size} resources: ${unusable.joinToString(limit = 10)}")
            )
        }
        caldavDao
                .getRemoteObjects(caldavCalendar.uuid!!)
                .subtract(members.map { it.hrefName() })
                .takeIf { it.isNotEmpty() }
                ?.let {
                    Logger.d(TAG) { "DELETED $it" }
                    val tasks = caldavDao.getTasks(caldavCalendar.uuid!!, it.toList())
                    taskDeleter.delete(tasks.map { it.task })
                }
        caldavCalendar.ctag = remoteCtag
        Logger.d(TAG) { "UPDATE $caldavCalendar" }
        caldavDao.update(caldavCalendar)
        Logger.d(TAG) { "Updating parents for ${caldavCalendar.uuid}" }
        caldavDao.updateParents(caldavCalendar.uuid!!)
        refreshBroadcaster.broadcastRefresh()
    }

    private suspend fun pushLocalChanges(
        account: CaldavAccount,
        caldavCalendar: CaldavCalendar,
        httpClient: HttpClient,
        httpUrl: Url,
        deleteOnly: Boolean = false,
    ) {
        for (task in caldavDao.getMoved(caldavCalendar.uuid!!)) {
            deleteRemoteResource(httpClient, httpUrl, caldavCalendar, task)
        }
        for (toPush in dirtyDao.getTasksToPush(caldavCalendar.uuid!!)) {
            if (deleteOnly && !toPush.task.isDeleted) continue
            pushTask(account, caldavCalendar, toPush.task, toPush.caldavTaskId, toPush.dirtyVersion, httpClient, httpUrl)
        }
    }

    private suspend fun deleteRemoteResource(
        httpClient: HttpClient,
        httpUrl: Url,
        calendar: CaldavCalendar,
        caldavTask: CaldavTask
    ): Boolean {
        try {
            val objectId = caldavTask.obj
                ?: run {
                    Logger.e(TAG) { "null obj for caldavTask.id=${caldavTask.id} task.id=${caldavTask.task}" }
                    caldavTask.obj = caldavTask.remoteId?.let { CaldavTask.objectName(it) }
                    caldavTask.obj
                }
            if (objectId?.isNotBlank() == true) {
                val remote = DavResource(
                    httpClient = httpClient,
                    location = httpUrl.child(objectId),
                )
                remote.delete {}
            }
        } catch (e: HttpException) {
            if (e.statusCode != 404) {
                Logger.e(e) { e.message.orEmpty() }
                return false
            }
        } catch (e: IOException) {
            Logger.e(e) { e.message.orEmpty() }
            return false
        }
        caldavDao.delete(caldavTask)
        return true
    }

    private suspend fun pushTask(
        account: CaldavAccount,
        calendar: CaldavCalendar,
        task: Task,
        caldavTaskId: Long,
        dirtyVersion: Long?,
        httpClient: HttpClient,
        httpUrl: Url
    ) {
        val caldavTask = caldavDao.getCaldavTaskById(caldavTaskId) ?: return
        Logger.d(TAG) { "pushing caldavTask=$caldavTask task=$task" }
        if (task.isDeleted) {
            if (deleteRemoteResource(httpClient, httpUrl, calendar, caldavTask)) {
                taskDeleter.delete(task)
            }
            return
        }
        dirtyDao.withDirtyVersion(caldavTaskId, dirtyVersion) {
            val data = iCal.toVtodo(account, calendar, caldavTask, task)
            val requestBody = ByteArrayContent(data, MIME_ICALENDAR)
            val objPath = caldavTask.obj
                ?: run {
                    Logger.e(TAG) { "null obj for caldavTask.id=${caldavTask.id} task.id=${task.id}" }
                    caldavTask.obj = caldavTask.remoteId?.let { CaldavTask.objectName(it) }
                    caldavTask.obj
                }
                ?: throw IllegalStateException("Push failed - missing UUID")

            try {
                val remote = DavResource(
                    httpClient = httpClient,
                    location = httpUrl.child(objPath),
                )
                remote.put(requestBody) {
                    fromHttpResponse(it)?.eTag?.takeIf(String::isNotBlank)?.let { etag ->
                        caldavTask.etag = etag
                    }
                    vtodoCache.putVtodo(calendar, caldavTask, data.decodeToString())
                }
            } catch (e: HttpException) {
                Logger.e(e) { e.message.orEmpty() }
                throw e
            }
            caldavDao.update(caldavTask)
        }
        Logger.d(TAG) { "SENT $caldavTask" }
    }

    suspend fun Response.principals(
        account: CaldavAccount,
        list: CaldavCalendar
    ): List<PrincipalAccess> {
        val access = ArrayList<PrincipalAccess>()
        this[Invite::class]
            ?.sharees
            ?.filter { it.href?.let { href -> !isCurrentUser(href) } ?: false }
            ?.map {
                val principal = principalDao.getOrCreatePrincipal(
                    account,
                    it.href!!,
                    it.properties
                        .find { p -> p is DisplayName }
                        ?.let { name -> (name as DisplayName).displayName }
                )
                principalDao.getOrCreateAccess(
                    list,
                    principal,
                    invite = it.response?.toStatus ?: INVITE_UNKNOWN,
                    access = it.access?.access?.toAccess ?: ACCESS_UNKNOWN
                )
            }
            ?.let { access.addAll(it) }
        this[OCInvite::class]?.users
            ?.map {
                val principal = principalDao.getOrCreatePrincipal(account, it.href)
                principalDao.getOrCreateAccess(
                    list,
                    principal,
                    it.response.toStatus,
                    it.access.access.toAccess
                )
            }
            ?.let {
                if (!isOwncloudOwner) {
                    this@principals[OCOwnerPrincipal::class]?.owner?.let { href ->
                        val principal = principalDao.getOrCreatePrincipal(account, href)
                        access.add(principalDao.getOrCreateAccess(
                            list,
                            principal,
                            INVITE_ACCEPTED,
                            ACCESS_OWNER
                        ))
                    }
                }
                access.addAll(it)
            }
        return access
    }

    companion object {
        private val GONE_STATUSES = setOf(403, 404, 410)

        private val HttpException.displayMessage: String
            get() = httpStatusMessage(statusCode)

        val Response.ctag: String?
            get() = this[SyncToken::class]?.token ?: this[GetCTag::class]?.cTag

        private fun Url.child(segment: String): Url =
            URLBuilder(this).appendPathSegments(segment, encodeSlash = true).build()

        val Response.accessLevel: Int
            get() {
                this[ShareAccess::class]?.access?.let {
                    return when (it) {
                        NOT_SHARED, SHARED_OWNER -> ACCESS_OWNER
                        READ_WRITE -> ACCESS_READ_WRITE
                        NO_ACCESS, READ -> ACCESS_READ_ONLY
                        else -> ACCESS_UNKNOWN
                    }
                }
                if (isOwncloudOwner) {
                    return ACCESS_OWNER
                }
                return when (this[CurrentUserPrivilegeSet::class]?.mayWriteContent) {
                    false -> ACCESS_READ_ONLY
                    else -> ACCESS_READ_WRITE
                }
        }

        private val Response.isOwncloudOwner: Boolean
            get() = this[OCOwnerPrincipal::class]?.owner?.let { isCurrentUser(it) } ?: false

        private fun Response.isCurrentUser(href: String) =
            this[CurrentUserPrincipal::class]?.href?.endsWith("$href/") == true

        private val Property.Name.toAccess: Int
            get() = when (this) {
                SHARED_OWNER, OCAccess.SHARED_OWNER -> ACCESS_OWNER
                READ_WRITE, OCAccess.READ_WRITE -> ACCESS_READ_WRITE
                READ, OCAccess.READ -> ACCESS_READ_ONLY
                else -> ACCESS_UNKNOWN
            }

        private val Property.Name.toStatus: Int
            get() = when (this) {
                Sharee.INVITE_ACCEPTED, OCUser.INVITE_ACCEPTED -> INVITE_ACCEPTED
                Sharee.INVITE_NORESPONSE, OCUser.INVITE_NORESPONSE -> INVITE_NO_RESPONSE
                Sharee.INVITE_DECLINED, OCUser.INVITE_DECLINED -> INVITE_DECLINED
                Sharee.INVITE_INVALID, OCUser.INVITE_INVALID -> INVITE_INVALID
                else -> INVITE_UNKNOWN
            }
    }
}
