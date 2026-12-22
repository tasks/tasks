package org.tasks.time

import androidx.compose.runtime.Composable
import org.koin.compose.koinInject
import org.tasks.compose.AppPlatform

@Composable
fun is24HourFormat(): Boolean = koinInject<AppPlatform>().is24HourFormat()
