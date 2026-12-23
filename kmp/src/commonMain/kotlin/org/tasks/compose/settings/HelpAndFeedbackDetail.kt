package org.tasks.compose.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.tasks.compose.components.SymbolIcon
import org.tasks.extensions.restartApplication
import org.tasks.logging.LogExporter
import org.tasks.preferences.TasksPreferences
import org.tasks.themes.TasksIcons
import org.tasks.viewmodel.HelpAndFeedbackViewModel
import tasks.kmp.generated.resources.Res
import tasks.kmp.generated.resources.about
import tasks.kmp.generated.resources.back
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.MaterialTheme

@Composable
fun HelpAndFeedbackDetail(
    onNavigateBack: () -> Unit,
) {
    val viewModel = koinViewModel<HelpAndFeedbackViewModel>()
    val uriHandler = LocalUriHandler.current
    val tasksPreferences = koinInject<TasksPreferences>()
    val logExporter = if (viewModel.showSendLogs) koinInject<LogExporter>() else null
    val scope = rememberCoroutineScope()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets
            .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.about)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        SymbolIcon(
                            name = TasksIcons.ARROW_BACK,
                            contentDescription = stringResource(Res.string.back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            HelpAndFeedbackContent(
                viewModel = viewModel,
                openUri = { uriHandler.openUri(it) },
                onRestartApplication = { restartApplication() },
                onSendLogs = logExporter?.let { exporter -> { scope.launch { exporter.export() } } },
                onCollectStatisticsChanged = { enabled ->
                    scope.launch {
                        tasksPreferences.setCollectStatistics(enabled)
                    }
                },
            )
        }
    }
}
