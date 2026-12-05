package org.tasks.sync.microsoft

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.todoroo.astrid.activity.TaskListFragment
import dagger.hilt.android.AndroidEntryPoint
import org.tasks.ShortcutManager
import org.tasks.analytics.Firebase
import org.tasks.billing.PurchaseActivity
import org.tasks.compose.ColorWheelDialog
import org.tasks.compose.settings.ListSettingsScreen
import org.tasks.compose.settings.addShortcutCallback
import org.tasks.compose.settings.addWidgetCallback
import org.tasks.compose.settings.setReloadResult
import org.tasks.filters.ListGroupStore
import org.tasks.preferences.DefaultFilterProvider
import org.tasks.preferences.TasksPreferences
import org.tasks.themes.TasksTheme
import javax.inject.Inject

@AndroidEntryPoint
class MicrosoftListSettingsActivity : AppCompatActivity() {

    @Inject lateinit var defaultFilterProvider: DefaultFilterProvider
    @Inject lateinit var firebase: Firebase
    @Inject lateinit var shortcutManager: ShortcutManager
    @Inject lateinit var tasksPreferences: TasksPreferences

    private val viewModel: MicrosoftListSettingsHiltViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            TasksTheme {
                var showColorWheel by rememberSaveable { mutableStateOf(false) }

                val state by viewModel.state.collectAsStateWithLifecycle()
                val primaryColor = MaterialTheme.colorScheme.primary

                ListSettingsScreen(
                    viewModel = viewModel,
                    onSave = {
                        viewModel.save(
                            onDismiss = { finish() },
                            onComplete = { calendar ->
                                viewModel.state.value.account?.let { setReloadResult(calendar, it) }
                                finish()
                            },
                        )
                    },
                    onDelete = {
                        viewModel.delete {
                            setResult(
                                Activity.RESULT_OK,
                                Intent(TaskListFragment.ACTION_DELETED),
                            )
                            finish()
                        }
                    },
                    onNavigateBack = { finish() },
                    onSelectColor = {
                        viewModel.selectColor(it?.originalColor ?: 0)
                    },
                    onColorWheelSelected = {
                        viewModel.closeColorPicker()
                        showColorWheel = true
                    },
                    onSubscribe = { source ->
                        startActivity(
                            Intent(this, PurchaseActivity::class.java)
                                .putExtra(PurchaseActivity.EXTRA_SOURCE, source)
                        )
                    },
                    onAddShortcut = remember { addShortcutCallback(viewModel.state::value, primaryColor, defaultFilterProvider, firebase, shortcutManager) { onSaved -> viewModel.save(onDismiss = { viewModel.state.value.calendar?.let(onSaved) }, onComplete = onSaved) } },
                    onAddWidget = remember { addWidgetCallback(viewModel.state::value, defaultFilterProvider, firebase) { onSaved -> viewModel.save(onDismiss = { viewModel.state.value.calendar?.let(onSaved) }, onComplete = onSaved) } },
                    listGroups = remember { ListGroupStore(tasksPreferences) },
                )

                if (showColorWheel) {
                    ColorWheelDialog(
                        initialColor = state.color,
                        onColorSelected = viewModel::setColor,
                        onCancel = {
                            showColorWheel = false
                            viewModel.openColorPicker()
                        },
                        onDismiss = { showColorWheel = false },
                    )
                }
            }
        }
    }
}
