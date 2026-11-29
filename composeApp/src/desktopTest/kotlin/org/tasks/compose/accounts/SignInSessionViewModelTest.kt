package org.tasks.compose.accounts

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.tasks.auth.OAuthProvider
import org.tasks.auth.SignInHandler
import org.mockito.kotlin.mock
import org.tasks.billing.PurchaseState

@OptIn(ExperimentalCoroutinesApi::class)
class SignInSessionViewModelTest {
    private var built = 0
    private val signIns = mutableListOf<Platform>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theSignInHandlerIsNotBuiltUntilSomeoneSignsIn() {
        val viewModel = viewModel()
        viewModel.session.state.value

        assertEquals(0, built)

        viewModel.session.signIn(Platform.MICROSOFT)

        assertEquals(1, built)
        assertEquals(listOf(Platform.MICROSOFT), signIns)
    }

    @Test
    fun theSignInHandlerIsBuiltOncePerWindow() {
        val viewModel = viewModel()

        viewModel.session.signIn(Platform.MICROSOFT)
        viewModel.session.signIn(Platform.TASKS_ORG)

        assertEquals(1, built)
    }

    private fun viewModel() = SignInSessionViewModel(
        signInHandler = lazy {
            built++
            object : SignInHandler {
                override suspend fun signIn(
                    platform: Platform,
                    provider: OAuthProvider?,
                    loginHint: String?,
                    onAuthorized: () -> Unit,
                ) {
                    signIns += platform
                }
            }
        },
        purchaseState = object : PurchaseState {
            override val hasTasksAccount = false
            override val hasPro = false
            override val hasTasksSubscription = false
        },
        reporting = mock(),
    )
}
