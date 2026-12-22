package org.tasks.extensions

import org.koin.mp.KoinPlatform
import org.tasks.compose.AppPlatform

fun restartApplication() = KoinPlatform.getKoin().get<AppPlatform>().restartApplication()
