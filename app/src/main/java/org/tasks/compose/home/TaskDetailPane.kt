package org.tasks.compose.home

import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.fragment.compose.AndroidFragment
import androidx.fragment.compose.rememberFragmentState
import com.todoroo.astrid.activity.TaskEditFragment
import com.todoroo.astrid.activity.TaskEditFragment.Companion.EXTRA_TASK
import org.tasks.kmp.org.tasks.compose.rememberImeState
import org.tasks.data.entity.Task

@Composable
fun TaskDetailPane(
    task: Task?,
    showPlaceholder: Boolean,
    windowInsets: PaddingValues,
) {
    val direction = LocalLayoutDirection.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = windowInsets.calculateTopPadding(),
                start = windowInsets.calculateStartPadding(direction),
                end = windowInsets.calculateEndPadding(direction),
                bottom = if (rememberImeState().value)
                    WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                else
                    windowInsets.calculateBottomPadding()
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (task == null) {
            if (showPlaceholder) {
                Icon(
                    painter = painterResource(org.tasks.kmp.R.drawable.ic_launcher_no_shadow_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(192.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            key(task) {
                AndroidFragment<TaskEditFragment>(
                    fragmentState = rememberFragmentState(),
                    arguments = remember(task) {
                        Bundle().apply { putParcelable(EXTRA_TASK, task) }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
