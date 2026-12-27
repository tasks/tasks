package org.tasks

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.defaultPopTransitionSpec
import androidx.navigation3.ui.defaultPredictivePopTransitionSpec
import androidx.navigation3.ui.defaultTransitionSpec

internal fun keepsAnEntryOnScreen(from: List<NavEntry<*>>, to: List<NavEntry<*>>): Boolean {
    val shown = from.mapTo(HashSet()) { it.contentKey }
    return to.any { it.contentKey in shown }
}

private val instant = EnterTransition.None togetherWith ExitTransition.None

private fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.repanes() =
    keepsAnEntryOnScreen(initialState.entries, targetState.entries)

internal fun <T : Any> sceneTransitionSpec(): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform {
    val default = defaultTransitionSpec<T>()
    return { if (repanes()) instant else default() }
}

internal fun <T : Any> scenePopTransitionSpec(): AnimatedContentTransitionScope<Scene<T>>.() -> ContentTransform {
    val default = defaultPopTransitionSpec<T>()
    return { if (repanes()) instant else default() }
}

internal fun <T : Any> scenePredictivePopTransitionSpec(): AnimatedContentTransitionScope<Scene<T>>.(Int) -> ContentTransform {
    val default = defaultPredictivePopTransitionSpec<T>()
    return { swipeEdge -> if (repanes()) instant else default(swipeEdge) }
}
