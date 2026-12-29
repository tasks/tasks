package org.tasks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import org.tasks.filters.CaldavFilter
import org.tasks.viewmodel.FilterPickerViewModel
import org.tasks.viewmodel.TaskEditViewModel

@Composable
fun TaskEditPane(
    viewModel: TaskEditViewModel,
    filterPickerViewModel: FilterPickerViewModel,
    onOpenSubtask: (taskId: Long, remoteId: String, isDraft: Boolean) -> Unit,
    onClose: () -> Unit,
    onListsChanged: () -> Unit,
    newListDialog: @Composable (accountId: Long, onDismiss: (CaldavFilter?) -> Unit) -> Unit,
    onSignIn: () -> Unit = {},
    backHandlerEnabled: Boolean = true,
    filterTint: Int = 0,
    celebrations: Int = 0,
    startInset: Dp = TaskEditIslandInset,
) {
    var newListAccountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var newListOpenedAt by rememberSaveable { mutableIntStateOf(celebrations) }

    TaskEditScreen(
        viewModel = viewModel,
        filterPickerViewModel = filterPickerViewModel,
        onCreateList = { accountId ->
            newListAccountId = accountId
            newListOpenedAt = celebrations
        },
        onSignIn = onSignIn,
        backHandlerEnabled = backHandlerEnabled,
        filterTint = filterTint,
        onOpenSubtask = onOpenSubtask,
        startInset = startInset,
        onClose = onClose,
    )

    newListAccountId?.takeIf { newListOpenedAt == celebrations }?.let { accountId ->
        newListDialog(accountId) { created ->
            newListAccountId = null
            onListsChanged()
            created?.let { viewModel.setList(it) }
        }
    }
}
