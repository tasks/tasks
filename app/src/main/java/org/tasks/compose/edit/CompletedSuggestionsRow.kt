package org.tasks.compose.edit

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.tasks.R
import org.tasks.compose.TaskEditRow
import org.tasks.compose.components.SymbolIcon
import org.tasks.data.entity.Task
import org.tasks.themes.TasksIcons

/**
 * Under the title of a new task: completed tasks of the same list with a matching title. A tap
 * puts that task back on the list instead of creating a new one.
 */
@Composable
fun CompletedSuggestionsRow(
    suggestions: List<Task>,
    onClick: (Task) -> Unit,
) {
    TaskEditRow(
        icon = {
            SymbolIcon(
                name = TasksIcons.HISTORY,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp, end = 20.dp, bottom = 8.dp),
            )
        },
        content = {
            Column(modifier = Modifier.padding(top = 10.dp, bottom = 8.dp, end = 16.dp)) {
                Text(
                    text = stringResource(R.string.completed_suggestions_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                suggestions.forEach { task ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clickable { onClick(task) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SymbolIcon(
                            name = TasksIcons.CHECK_CIRCLE,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = task.title.orEmpty(),
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = TextDecoration.LineThrough,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.completed_suggestion_put_back),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
    )
}
