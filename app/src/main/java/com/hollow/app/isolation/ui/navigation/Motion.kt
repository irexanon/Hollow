package com.hollow.app.isolation.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset

/**
 * Material 3 Expressive motion specs:
 * Uses expressive spatial springs for physical slides/scales and emphasized cubic curves for fades.
 */
object Motion {
    private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    private const val ENTER_MS = 260
    private const val EXIT_MS = 170

    fun expressiveSpatialOffsetSpec(): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = 0.82f,
        stiffness = 480f
    )

    fun expressiveSpatialFloatSpec(): FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.80f,
        stiffness = 480f
    )

    // Push/pop inside a flow (expressive shared-axis X, 1/4 width spring slide + soft scale)
    fun sharedAxisEnter(forward: Boolean): EnterTransition =
        slideInHorizontally(expressiveSpatialOffsetSpec()) { w -> if (forward) w / 4 else -w / 4 } +
            fadeIn(tween(ENTER_MS, easing = EmphasizedDecelerate)) +
            scaleIn(
                initialScale = if (forward) 0.96f else 1.02f,
                animationSpec = expressiveSpatialFloatSpec()
            )

    fun sharedAxisExit(forward: Boolean): ExitTransition =
        slideOutHorizontally(tween(EXIT_MS, easing = EmphasizedAccelerate)) { w -> if (forward) -w / 5 else w / 5 } +
            fadeOut(tween(EXIT_MS, easing = EmphasizedAccelerate))

    // Expressive fade-through (scale 0.96 -> 1 with spring)
    fun fadeThroughEnter(): EnterTransition =
        fadeIn(tween(ENTER_MS, easing = EmphasizedDecelerate)) +
            scaleIn(initialScale = 0.96f, animationSpec = expressiveSpatialFloatSpec())

    fun fadeThroughExit(): ExitTransition =
        fadeOut(tween(EXIT_MS, easing = EmphasizedAccelerate))

    // Bottom-tab peer switch (full-width spring slide + fade)
    fun tabEnter(forward: Boolean): EnterTransition =
        slideInHorizontally(expressiveSpatialOffsetSpec()) { w -> if (forward) w else -w } +
            fadeIn(tween(ENTER_MS / 2, easing = EmphasizedDecelerate))

    fun tabExit(forward: Boolean): ExitTransition =
        slideOutHorizontally(tween(EXIT_MS, easing = EmphasizedAccelerate)) { w -> if (forward) -w else w } +
            fadeOut(tween(EXIT_MS, easing = EmphasizedAccelerate))

    // Preview / viewer (scale from 0.86 with expressive spring)
    fun previewEnter(): EnterTransition =
        fadeIn(tween(ENTER_MS / 2)) +
            scaleIn(initialScale = 0.88f, animationSpec = expressiveSpatialFloatSpec())

    fun previewExit(): ExitTransition =
        fadeOut(tween(EXIT_MS)) +
            scaleOut(targetScale = 0.93f, animationSpec = tween(EXIT_MS, easing = EmphasizedAccelerate))
}
