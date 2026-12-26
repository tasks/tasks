package org.tasks.compose.settings

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import com.todoroo.andlib.utility.AndroidUtilities.atLeastS
import org.tasks.R
import org.tasks.ShortcutManager
import org.tasks.ShortcutManager.ShortcutResult
import org.tasks.activities.BaseListSettingsActivity.Companion.createShortcutIcon
import org.tasks.analytics.Firebase
import org.tasks.compose.HomeScreenPins
import org.tasks.data.UUIDHelper
import org.tasks.filters.Filter
import org.tasks.intents.TaskIntents
import org.tasks.preferences.DefaultFilterProvider
import org.tasks.themes.contentColorFor
import org.tasks.widget.RequestPinWidgetReceiver
import org.tasks.widget.RequestPinWidgetReceiver.Companion.EXTRA_COLOR
import org.tasks.widget.RequestPinWidgetReceiver.Companion.EXTRA_FILTER
import org.tasks.widget.TasksWidget

class AndroidHomeScreenPins(
    private val context: Context,
    private val defaultFilterProvider: DefaultFilterProvider,
    private val firebase: Firebase,
    private val shortcutManager: ShortcutManager,
) : HomeScreenPins {
    override val canPinShortcut: Boolean
        get() = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    override val canPinWidget: Boolean
        get() = context.getSystemService(AppWidgetManager::class.java)?.isRequestPinAppWidgetSupported == true

    override suspend fun pinShortcut(filter: Filter, title: String, icon: String?, color: Int) =
        context.createShortcut(
            filter = filter,
            title = title,
            icon = icon,
            color = Color(color),
            defaultFilterProvider = defaultFilterProvider,
            firebase = firebase,
            shortcutManager = shortcutManager,
        )

    override fun pinWidget(filter: Filter, color: Int) =
        context.createWidget(
            filter = filter,
            color = color,
            defaultFilterProvider = defaultFilterProvider,
            firebase = firebase,
        )
}

suspend fun Context.createShortcut(
    filter: Filter,
    title: String,
    icon: String?,
    color: Color,
    defaultFilterProvider: DefaultFilterProvider,
    firebase: Firebase,
    shortcutManager: ShortcutManager,
) {
    val filterId = defaultFilterProvider.getFilterPreferenceValue(filter)
    val shortcutInfo = ShortcutInfoCompat.Builder(this, UUIDHelper.newUUID())
        .setShortLabel(title.takeIf { it.isNotBlank() } ?: getString(R.string.app_name))
        .setIcon(
            icon?.let {
                try {
                    createShortcutIcon(
                        context = this,
                        backgroundColor = color,
                        icon = it,
                        iconColor = contentColorFor(color.toArgb()),
                    )
                } catch (e: Exception) {
                    firebase.reportException(e)
                    null
                }
            } ?: createShortcutIcon(this, backgroundColor = color)
        )
        .setIntent(TaskIntents.getTaskListByIdIntent(this, filterId))
        .build()

    val result = shortcutManager.createShortcut(shortcutInfo, launcherRequest = false, source = "settings_activity")
    if (result == ShortcutResult.Failed) {
        Toast.makeText(applicationContext, R.string.shortcut_creation_failed, Toast.LENGTH_LONG).show()
    }
}

fun Context.createWidget(
    filter: Filter,
    color: Int,
    defaultFilterProvider: DefaultFilterProvider,
    firebase: Firebase,
) {
    val appWidgetManager = getSystemService(AppWidgetManager::class.java) ?: return
    if (appWidgetManager.isRequestPinAppWidgetSupported) {
        val provider = ComponentName(this, TasksWidget::class.java)
        val configIntent = Intent(this, RequestPinWidgetReceiver::class.java).apply {
            action = RequestPinWidgetReceiver.ACTION_CONFIGURE_WIDGET
            putExtra(EXTRA_FILTER, defaultFilterProvider.getFilterPreferenceValue(filter))
            putExtra(EXTRA_COLOR, color)
        }
        val successCallback = PendingIntent.getBroadcast(
            this,
            filter.hashCode(),
            configIntent,
            if (atLeastS()) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_UPDATE_CURRENT
        )
        appWidgetManager.requestPinAppWidget(provider, null, successCallback)
        firebase.logEvent(R.string.event_create_widget, R.string.param_type to "settings_activity")
    }
}
