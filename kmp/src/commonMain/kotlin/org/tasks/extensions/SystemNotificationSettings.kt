package org.tasks.extensions

import org.koin.mp.KoinPlatform
import org.tasks.compose.AppPlatform

fun openSystemNotificationSettings() =
    KoinPlatform.getKoin().get<AppPlatform>().openSystemNotificationSettings()
