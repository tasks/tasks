package org.tasks.compose.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tasks.data.entity.CaldavAccount
import org.tasks.viewmodel.DeleteAccountState
import org.tasks.viewmodel.TasksAccountState

@OptIn(ExperimentalTestApi::class)
class DeleteAccountDialogTest {

    private val tasksAccount = CaldavAccount(
        id = 1,
        uuid = "uuid",
        name = "user@example.org",
        username = "google_1",
        password = "secret",
        accountType = CaldavAccount.TYPE_TASKS,
    )

    private var deletes = 0
    private var dismissals = 0
    private var leaves = 0
    private var sponsors = 0

    @Test
    fun theDeleteButtonWaitsForTheWord() = runComposeUiTest {
        setContent { Screen() }
        openDialog()
        assertShows("Type DELETE to confirm")
        onNodeWithText("Delete").assertIsNotEnabled()

        onNode(hasSetTextAction()).performTextInput("user@example.org")
        onNodeWithText("Delete").assertIsNotEnabled()

        onNode(hasSetTextAction()).performTextClearance()
        onNode(hasSetTextAction()).performTextInput("  Delete ")
        onNodeWithText("Delete").assertIsEnabled()
    }

    @Test
    fun deletingAsksTheAccountToBeDeleted() = runComposeUiTest {
        setContent { Screen() }
        openDialog()
        onNode(hasSetTextAction()).performTextInput("DELETE")

        onNodeWithText("Delete").performClick()

        assertEquals(1, deletes)
    }

    @Test
    fun aDeleteInFlightCannotBeStartedTwice() = runComposeUiTest {
        var state by mutableStateOf(DeleteAccountState.Idle)
        setContent { Screen(deleteAccount = state) }
        openDialog()
        onNode(hasSetTextAction()).performTextInput("DELETE")
        onNodeWithText("Delete").assertIsEnabled()

        state = DeleteAccountState.Deleting
        waitForIdle()

        assertMissing("Delete")
        onNodeWithText("Cancel").assertIsNotEnabled()
    }

    @Test
    fun aFailedDeleteSaysTheAccountIsStillThere() = runComposeUiTest {
        setContent { Screen(deleteAccount = DeleteAccountState.Failed) }
        openDialog()

        assertShows("Your account was not deleted. Please try again.")
        onNode(hasSetTextAction()).performTextInput("DELETE")
        onNodeWithText("Delete").assertIsEnabled()
    }

    @Test
    fun aPlaySubscriberIsToldToCancelInPlay() = runComposeUiTest {
        setContent { Screen(paidProvider = "google_play") }
        openDialog()

        assertShows("This does not cancel your Google Play subscription. Cancel it in Google Play or you will keep being charged.")
        assertShows("Cancel subscription")
    }

    @Test
    fun aSponsorIsSentToGitHub() = runComposeUiTest {
        setContent { Screen(paidProvider = "github_sponsor") }
        openDialog()

        assertShows("This does not end your GitHub sponsorship. Manage it on GitHub.")
        onNodeWithText("Cancel subscription").performClick()

        assertEquals(1, sponsors)
    }

    @Test
    fun withoutASubscriptionThereIsNothingToCancel() = runComposeUiTest {
        setContent { Screen() }
        openDialog()

        assertTrue(
            onAllNodes(hasText("subscription", substring = true)).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun aDeletedAccountSaysSoAndLeaves() = runComposeUiTest {
        var state by mutableStateOf(DeleteAccountState.Deleting)
        setContent { Screen(deleteAccount = state) }
        openDialog()

        state = DeleteAccountState.Deleted
        awaitText("Your Tasks.org account has been deleted.")

        onNodeWithText("OK").performClick()

        assertEquals(1, leaves)
        assertEquals(0, dismissals)
    }

    @Test
    fun theOverflowMenuOpensTheDialog() = runComposeUiTest {
        var opened = 0
        setContent { AccountOverflowMenu(onDeleteAccount = { opened++ }) }

        onNodeWithContentDescription("More options").performClick()
        onNodeWithText("Delete account").performClick()

        assertEquals(1, opened)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.openDialog() {
        awaitText(
            "Your Tasks.org account will be permanently deleted. This cannot be undone!"
        )
    }

    private fun androidx.compose.ui.test.ComposeUiTest.assertMissing(text: String) = assertTrue(
        text,
        onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty(),
    )

    private fun androidx.compose.ui.test.ComposeUiTest.assertShows(text: String) = assertTrue(
        text,
        onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty(),
    )

    private fun androidx.compose.ui.test.ComposeUiTest.awaitText(text: String) =
        waitUntil { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Composable
    private fun Screen(
        account: CaldavAccount = tasksAccount,
        deleteAccount: DeleteAccountState = DeleteAccountState.Idle,
        paidProvider: String? = null,
    ) {
        TasksAccountScreen(
            state = TasksAccountState(
                account = account,
                deleteAccount = deleteAccount,
                paidProvider = paidProvider,
            ),
            onSignIn = {},
            onSubscribe = {},
            onOpenSponsor = { sponsors++ },
            onCopyEmail = {},
            onRegenerateEmail = {},
            onSelectCalendar = {},
            onDeletePassword = { _, _ -> },
            onGeneratePassword = {},
            onOpenAppPasswordsInfo = {},
            onCopyField = { _, _ -> },
            onClearNewPassword = {},
            onRefreshPasswords = {},
            onOpenHelp = {},
            onAddAccount = {},
            onModifySubscription = {},
            onCancelSubscription = {},
            onLogout = {},
            showDeleteAccountDialog = true,
            onDeleteAccount = { deletes++ },
            onDismissDeleteAccount = { dismissals++ },
            onAccountDeleted = { leaves++ },
            onAcceptTos = {},
            onViewTos = {},
            onDismissTos = {},
        )
    }
}
