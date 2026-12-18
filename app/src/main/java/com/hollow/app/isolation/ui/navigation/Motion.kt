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
 * Material 3 Expressive motion specs aligned with MD3 easing, duration, and spring physics:
 * - Emphasized decelerate (enter), emphasized accelerate (exit), and standard spatial springs.
 */
object Motion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    private const val ENTER_MS = 280
    private const val EXIT_MS = 190
    private const val SETUP_ENTER_MS = 300
    private const val SETUP_EXIT_MS = 200

    fun expressiveSpatialOffsetSpec(): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = 0.84f,
        stiffness = 460f
    )

    fun expressiveSpatialFloatSpec(): FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 460f
    )

    fun expressiveEffectsFloatSpec(): FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 620f
    )

    // Push/pop inside a flow (MD3 shared-axis X with symmetric spatial spring + emphasized fade)
    fun sharedAxisEnter(forward: Boolean): EnterTransition =
        slideInHorizontally(expressiveSpatialOffsetSpec()) { w -> if (forward) w / 4 else -w / 4 } +
            fadeIn(tween(ENTER_MS, easing = EmphasizedDecelerate)) +
            scaleIn(
                initialScale = if (forward) 0.96f else 1.02f,
                animationSpec = expressiveSpatialFloatSpec()
            )

    fun sharedAxisExit(forward: Boolean): ExitTransition =
        slideOutHorizontally(tween(EXIT_MS, easing = EmphasizedAccelerate)) { w -> if (forward) -w / 5 else w / 5 } +
            fadeOut(tween(EXIT_MS, easing = EmphasizedAccelerate)) +
            scaleOut(
                targetScale = if (forward) 0.98f else 0.95f,
                animationSpec = tween(EXIT_MS, easing = EmphasizedAccelerate)
            )

    // Setup wizard step transition (smooth MD3 horizontal shared axis)
    fun setupStepEnter(forward: Boolean): EnterTransition =
        slideInHorizontally(expressiveSpatialOffsetSpec()) { w -> if (forward) w / 3 else -w / 3 } +
            fadeIn(tween(SETUP_ENTER_MS, easing = EmphasizedDecelerate))

    fun setupStepExit(forward: Boolean): ExitTransition =
        slideOutHorizontally(tween(SETUP_EXIT_MS, easing = EmphasizedAccelerate)) { w -> if (forward) -w / 4 else w / 4 } +
            fadeOut(tween(SETUP_EXIT_MS, easing = EmphasizedAccelerate))

    // Root gate transitions (Lock -> Onboarding -> Dashboard)
    fun rootStageEnter(): EnterTransition =
        fadeIn(tween(320, easing = EmphasizedDecelerate)) +
            scaleIn(initialScale = 0.96f, animationSpec = expressiveSpatialFloatSpec())

    fun rootStageExit(): ExitTransition =
        fadeOut(tween(180, easing = EmphasizedAccelerate)) +
            scaleOut(targetScale = 1.02f, animationSpec = tween(180, easing = EmphasizedAccelerate))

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

    // Preview / viewer (scale from 0.88 with expressive spring)
    fun previewEnter(): EnterTransition =
        fadeIn(tween(ENTER_MS / 2)) +
            scaleIn(initialScale = 0.88f, animationSpec = expressiveSpatialFloatSpec())

    fun previewExit(): ExitTransition =
        fadeOut(tween(EXIT_MS)) +
            scaleOut(targetScale = 0.93f, animationSpec = tween(EXIT_MS, easing = EmphasizedAccelerate))
}
