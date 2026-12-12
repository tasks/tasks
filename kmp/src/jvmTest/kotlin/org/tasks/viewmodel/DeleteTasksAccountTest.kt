package org.tasks.viewmodel

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.tasks.InMemoryDataStore
import org.tasks.analytics.Reporting
import org.tasks.billing.EntitlementProvider
import org.tasks.billing.SubscriptionProvider
import org.tasks.caldav.CaldavClientFactory
import org.tasks.caldav.TasksAccountClient
import org.tasks.caldav.TasksAccountDataRepository
import org.tasks.caldav.TasksAccountResponse
import org.tasks.data.dao.CaldavDao
import org.tasks.data.entity.CaldavAccount
import org.tasks.fcm.PushTokenManager
import org.tasks.jobs.BackgroundWork
import org.tasks.preferences.TasksPreferences
import org.tasks.service.TaskDeleter

@OptIn(ExperimentalCoroutinesApi::class)
class DeleteTasksAccountTest {

    private val caldavDao: CaldavDao = mock()
    private val account = CaldavAccount(
        uuid = "uuid",
        name = "user@example.org",
        username = "google_1",
        password = "secret",
        accountType = CaldavAccount.TYPE_TASKS,
    )
    private val client: TasksAccountClient = mock()
    private val clientFactory: CaldavClientFactory = mock()
    private val taskDeleter: TaskDeleter = mock()
    private val pushTokenManager: PushTokenManager = mock()
    private val accountDataRepository: TasksAccountDataRepository = mock()
    private val subscriptionProvider: SubscriptionProvider = mock()

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        whenever(accountDataRepository.accountResponseFlow).thenReturn(flowOf(null))
        whenever(caldavDao.watchAccounts()).thenReturn(flowOf(listOf(account)))
        whenever(caldavDao.getAccountByUuid(any())).thenReturn(account)
        whenever(caldavDao.subscribeToCalendars()).thenReturn(flowOf(emptyList()))
        whenever(clientFactory.forTasksAccount(any())).thenReturn(client)
        whenever(client.deleteAccount()).thenReturn(true)
        whenever(subscriptionProvider.subscription).thenReturn(flowOf(null))
        Unit
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun deletesTheAccountOnTheServerAndThisDevice() = runBlocking {
        val viewModel = viewModel()

        viewModel.deleteAccount()

        verify(client).deleteAccount()
        verify(taskDeleter).delete(account)
        verify(accountDataRepository).clear()
        verify(subscriptionProvider).checkTier()
        viewModel.awaitDeleteState(DeleteAccountState.Deleted)
        Unit
    }

    @Test
    fun theDeadCredentialIsNotUsedToUnregisterPushAfterwards() = runBlocking {
        viewModel().deleteAccount()

        verify(pushTokenManager, never()).unregisterToken(any())
        Unit
    }

    @Test
    fun aFailureKeepsEverythingToRetry() = runBlocking {
        client.stub { onBlocking { deleteAccount() } doThrow RuntimeException("nope") }
        val viewModel = viewModel()

        viewModel.deleteAccount()

        verify(taskDeleter, never()).delete(any<CaldavAccount>())
        verify(accountDataRepository, never()).clear()
        viewModel.awaitDeleteState(DeleteAccountState.Failed)
        Unit
    }

    @Test
    fun aFailedCleanupStillSaysTheAccountIsGone() = runBlocking {
        taskDeleter.stub { onBlocking { delete(any<CaldavAccount>()) } doThrow RuntimeException("db") }
        val viewModel = viewModel()

        viewModel.deleteAccount()

        viewModel.awaitDeleteState(DeleteAccountState.Deleted)
        Unit
    }

    @Test
    fun aCancelledDeleteCanBeDismissedAndRetried() = runBlocking {
        client.stub { onBlocking { deleteAccount() } doThrow CancellationException("gone") }
        val viewModel = viewModel()

        try {
            viewModel.deleteAccount()
        } catch (_: CancellationException) {
        }

        viewModel.awaitDeleteState(DeleteAccountState.Idle)
        Unit
    }

    @Test
    fun aCleanupCancelledAfterTheServerDeletedStillSaysTheAccountIsGone() = runBlocking {
        taskDeleter.stub { onBlocking { delete(any<CaldavAccount>()) } doThrow CancellationException("gone") }
        val viewModel = viewModel()

        try {
            viewModel.deleteAccount()
        } catch (_: CancellationException) {
        }

        viewModel.awaitDeleteState(DeleteAccountState.Deleted)
        Unit
    }

    @Test
    fun anAccountWithoutAUsernameIsNotDeleted() = runBlocking {
        withAccount(account.copy(username = ""))

        viewModel().deleteAccount()

        verify(client, never()).deleteAccount()
        verify(taskDeleter, never()).delete(any<CaldavAccount>())
        Unit
    }

    @Test
    fun anAccountWithoutAPasswordIsNotDeleted() = runBlocking {
        withAccount(account.copy(password = ""))

        viewModel().deleteAccount()

        verify(client, never()).deleteAccount()
        verify(taskDeleter, never()).delete(any<CaldavAccount>())
        Unit
    }

    @Test
    fun aMissingAccountHasNothingToDelete() = runBlocking {
        whenever(caldavDao.watchAccounts()).thenReturn(flowOf(emptyList()))
        whenever(caldavDao.getAccountByUuid(any())).thenReturn(null)

        viewModel().deleteAccount()

        verify(client, never()).deleteAccount()
        Unit
    }

    @Test
    fun aMissingAccountIsLookedUpByUuid() = runBlocking {
        whenever(caldavDao.watchAccounts()).thenReturn(flowOf(emptyList()))

        viewModel().deleteAccount()

        verify(client).deleteAccount()
        Unit
    }

    @Test
    fun openingAnotherAccountStartsFresh() = runBlocking {
        whenever(client.deleteAccount()).thenReturn(false)
        val viewModel = viewModel()
        viewModel.deleteAccount()
        viewModel.awaitDeleteState(DeleteAccountState.Failed)

        viewModel.setAccountUuid("other")

        viewModel.awaitDeleteState(DeleteAccountState.Idle)
        Unit
    }

    @Test
    fun aMonthlySponsorIsToldTheSponsorshipContinues() = runBlocking {
        sponsoring(product = "monthly_05")

        viewModel().awaitPaidProvider(TasksAccountResponse.PROVIDER_GITHUB_SPONSOR)
        Unit
    }

    @Test
    fun anAnnualSponsorHasNothingThatRenews() = runBlocking {
        sponsoring(product = "annual_30")

        viewModel().awaitPaidProvider(null)
        Unit
    }

    @Test
    fun anAnnualSponsorOnThisDeviceHasNothingThatRenews() = runBlocking {
        sponsoring(product = null)
        whenever(subscriptionProvider.subscription).thenReturn(
            flowOf(
                SubscriptionProvider.SubscriptionInfo(
                    sku = "annual_30",
                    isMonthly = false,
                    isTasksSubscription = true,
                    provider = EntitlementProvider.GITHUB_SPONSOR,
                )
            )
        )

        viewModel().awaitPaidProvider(null)
        Unit
    }

    private suspend fun withAccount(account: CaldavAccount) {
        whenever(caldavDao.watchAccounts()).thenReturn(flowOf(listOf(account)))
        whenever(caldavDao.getAccountByUuid(any())).thenReturn(account)
    }

    private fun sponsoring(product: String?) {
        whenever(accountDataRepository.accountResponseFlow).thenReturn(
            flowOf(
                TasksAccountResponse(
                    subscription = TasksAccountResponse.Subscription(
                        free = false,
                        provider = TasksAccountResponse.PROVIDER_GITHUB_SPONSOR,
                    ),
                    supporter = listOf(
                        TasksAccountResponse.SupporterSource(
                            provider = TasksAccountResponse.PROVIDER_GITHUB_SPONSOR,
                            product = product,
                        )
                    ),
                )
            )
        )
    }

    private suspend fun TasksAccountViewModel.awaitPaidProvider(expected: String?) =
        withTimeout(5_000) { state.first { it.account != null && it.paidProvider == expected } }

    private suspend fun TasksAccountViewModel.awaitDeleteState(expected: DeleteAccountState) =
        withTimeout(5_000) { state.first { it.deleteAccount == expected } }

    private fun viewModel() = TasksAccountViewModel(
        provider = clientFactory,
        reporting = mock<Reporting>(),
        accountDataRepository = accountDataRepository,
        caldavDao = caldavDao,
        principalDao = mock(),
        backgroundWork = mock<BackgroundWork>(),
        pushTokenManager = pushTokenManager,
        taskDeleter = taskDeleter,
        tasksPreferences = TasksPreferences(InMemoryDataStore()),
        subscriptionProvider = subscriptionProvider,
        caldavUrl = "https://tasks.org",
    ).apply { setAccountUuid(account.uuid!!) }
}
