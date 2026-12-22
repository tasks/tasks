package org.tasks.board

import android.content.Context
import androidx.window.core.layout.WindowSizeClass
import androidx.window.layout.WindowMetricsCalculator
import androidx.window.layout.adapter.computeWindowSizeClass
import org.tasks.xr.isXrSupported

fun isBoardSupported(context: Context): Boolean =
    isXrSupported(context) ||
        WindowSizeClass.BREAKPOINTS_V1
            .computeWindowSizeClass(WindowMetricsCalculator.getOrCreate().computeCurrentWindowMetrics(context))
            .isAtLeastBreakpoint(
                WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND,
                WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND,
            )
