package org.tasks.xr

import android.content.Context
import androidx.compose.runtime.Composable

fun isXrSupported(context: Context): Boolean = false

@Composable
fun XrContent(content: @Composable () -> Unit) = content()
