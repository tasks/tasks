package org.tasks

import org.tasks.billing.BillingProvider

data class PlatformConfiguration(
    val versionCode: Int = 0,

    // Sync providers
    val supportsTasksOrg: Boolean = true,
    val supportsCaldav: Boolean = false,
    val supportsGoogleTasks: Boolean = false,
    val supportsMicrosoft: Boolean = false,
    val googleTasksRequiresPro: Boolean = false,
    val supportsOpenTasks: Boolean = false,
    val supportsEteSync: Boolean = false,

    // Platform features
    val supportsBackupImport: Boolean = false,
    val supportsGeofences: Boolean = false,
    val supportsCalendarEvents: Boolean = false,
    val billingProvider: BillingProvider,
    val appStore: AppStore = AppStore.NONE,
    val isAndroid: Boolean = false,
    val isLibre: Boolean = false,
    val supportsWidgets: Boolean = false,
    val supportsDesktopLinking: Boolean = false,
    val supportsPlayLinkRestore: Boolean = false,
    val supportsLogExport: Boolean = false,

    val supportsMcpServer: Boolean = false,

    val supportsNotifications: Boolean = true,

    val showNotificationsEnabledSwitch: Boolean = false,

    val supportsNotificationTroubleshooting: Boolean = false,
    val supportsSystemNotificationSettings: Boolean = false,
    val supportsOngoingNotifications: Boolean = false,
    val supportsBundledNotifications: Boolean = false,
    val supportsVoiceReminders: Boolean = false,
    val supportsCompletionSound: Boolean = false,
    val supportsSwipeToSnooze: Boolean = false,
    val supportsRingMode: Boolean = false,

    val supportsDynamicColor: Boolean = false,
    val supportsColorWheel: Boolean = false,
    val supportsLauncherIcon: Boolean = false,
    val supportsMarkdownToggle: Boolean = false,
    val supportsWallpaperTheme: Boolean = false,
    val supportsAutoNightTheme: Boolean = false,
    val supportsLanguageSelection: Boolean = false,
    val localeChangeRequiresRestart: Boolean = false,
)
