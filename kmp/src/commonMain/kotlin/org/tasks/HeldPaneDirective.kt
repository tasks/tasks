package org.tasks

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun rememberHeldPaneDirective(
    directive: PaneScaffoldDirective,
    showing: Boolean,
): PaneScaffoldDirective {
    var held by remember { mutableStateOf(directive) }
    val wasShowing = remember { BooleanArray(1) { showing } }
    val current = if (showing && wasShowing[0]) directive else held
    SideEffect {
        if (showing) held = directive
        wasShowing[0] = showing
    }
    return current
}
