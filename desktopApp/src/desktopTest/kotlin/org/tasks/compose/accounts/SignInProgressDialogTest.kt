package org.tasks.compose.accounts

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class SignInProgressDialogTest {
    private var cancels = 0
    private val back = DirectNavigationEventInput()
    private val owner = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(back) }
    }

    @Test
    fun backDoesNotCancelASignIn() = runComposeUiTest {
        show(SignInState.Loading)

        runOnIdle { back.backCompleted() }
        waitForIdle()

        assertEquals(0, cancels)
        onNodeWithText("Cancel").assertExists()
    }

    @Test
    fun theCancelButtonCancelsASignIn() = runComposeUiTest {
        show(SignInState.Loading)

        onNodeWithText("Cancel").performClick()

        assertEquals(1, cancels)
    }

    @Test
    fun aSignInBeingSavedCannotBeCancelled() = runComposeUiTest {
        show(SignInState.Finishing)

        onNodeWithText("Cancel").assertDoesNotExist()
    }

    private fun ComposeUiTest.show(state: SignInState) {
        setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                SignInProgressDialog(state, onCancel = { cancels++ })
            }
        }
        waitUntil {
            onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }
}
