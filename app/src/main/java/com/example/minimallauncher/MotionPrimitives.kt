package com.example.minimallauncher

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

internal val LocalReducedMotion = compositionLocalOf { false }

/**
 * False while a full-screen overlay is running its exit transition, so child screens
 * immediately disable their BackHandlers and cannot accept stray taps while dismissing.
 */
internal val LocalScreenActive = compositionLocalOf { true }

/**
 * Shared GPU-only motion vocabulary grounded in classical animation principles:
 * - Staging & depth (Home subtly recedes as built-in apps lift into view)
 * - Anticipation & follow-through (tactile press compression with damped spring rebound)
 * - Spatial continuity (directional push/pop for drill-down and month navigation)
 * - Strict 60fps discipline on budget hardware (only graphicsLayer transforms; 0ms in reducedMotion)
 */
internal object MotionTokens {
    const val OVERLAY_ENTER_MS = 240
    const val OVERLAY_EXIT_MS = 180
    const val DRILL_ENTER_MS = 220
    const val DRILL_EXIT_MS = 160
    const val MONTH_SLIDE_MS = 210
    const val MICRO_MS = 140

    /** Fast departure with smooth, deliberate settle (follow-through). */
    val EmphasizedDecel = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** Snappy, decisive exit without lingering. */
    val EmphasizedAccel = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    val TactileSpring = spring<Float>(
        dampingRatio = 0.68f,
        stiffness = Spring.StiffnessMedium
    )

    val BouncyAccentSpring = spring<Float>(
        dampingRatio = 0.52f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun overlayEnter(reducedMotion: Boolean): EnterTransition {
        if (reducedMotion) return EnterTransition.None
        return slideInVertically(
            animationSpec = tween(durationMillis = OVERLAY_ENTER_MS, easing = EmphasizedDecel),
            initialOffsetY = { fullHeight -> (fullHeight * 0.065f).toInt() }
        ) + scaleIn(
            animationSpec = tween(durationMillis = OVERLAY_ENTER_MS, easing = EmphasizedDecel),
            initialScale = 0.98f
        ) + fadeIn(
            animationSpec = tween(durationMillis = 150, easing = EmphasizedDecel)
        )
    }

    fun overlayExit(reducedMotion: Boolean): ExitTransition {
        if (reducedMotion) return ExitTransition.None
        return slideOutVertically(
            animationSpec = tween(durationMillis = OVERLAY_EXIT_MS, easing = EmphasizedAccel),
            targetOffsetY = { fullHeight -> (fullHeight * 0.05f).toInt() }
        ) + scaleOut(
            animationSpec = tween(durationMillis = OVERLAY_EXIT_MS, easing = EmphasizedAccel),
            targetScale = 0.985f
        ) + fadeOut(
            animationSpec = tween(durationMillis = 130, easing = EmphasizedAccel)
        )
    }

    fun horizontalDrill(forward: Boolean, reducedMotion: Boolean): ContentTransform {
        if (reducedMotion) {
            return ContentTransform(
                targetContentEnter = EnterTransition.None,
                initialContentExit = ExitTransition.None,
                sizeTransform = SizeTransform(clip = false)
            )
        }
        val enterOffset: (Int) -> Int = if (forward) { w -> (w * 0.14f).toInt() } else { w -> -(w * 0.10f).toInt() }
        val exitOffset: (Int) -> Int = if (forward) { w -> -(w * 0.07f).toInt() } else { w -> (w * 0.12f).toInt() }
        return ContentTransform(
            targetContentEnter = slideInHorizontally(
                animationSpec = tween(durationMillis = DRILL_ENTER_MS, easing = EmphasizedDecel),
                initialOffsetX = enterOffset
            ) + fadeIn(tween(durationMillis = 150, easing = EmphasizedDecel)),
            initialContentExit = slideOutHorizontally(
                animationSpec = tween(durationMillis = DRILL_EXIT_MS, easing = EmphasizedAccel),
                targetOffsetX = exitOffset
            ) + fadeOut(tween(durationMillis = 110, easing = EmphasizedAccel)),
            sizeTransform = SizeTransform(clip = false)
        )
    }

    fun sheetRise(entering: Boolean, reducedMotion: Boolean): ContentTransform {
        if (reducedMotion) {
            return ContentTransform(
                targetContentEnter = EnterTransition.None,
                initialContentExit = ExitTransition.None,
                sizeTransform = SizeTransform(clip = false)
            )
        }
        return if (entering) {
            ContentTransform(
                targetContentEnter = slideInVertically(
                    animationSpec = tween(durationMillis = DRILL_ENTER_MS, easing = EmphasizedDecel),
                    initialOffsetY = { h -> (h * 0.08f).toInt() }
                ) + fadeIn(tween(durationMillis = 150, easing = EmphasizedDecel)),
                initialContentExit = fadeOut(tween(durationMillis = 110, easing = EmphasizedAccel)),
                sizeTransform = SizeTransform(clip = false)
            )
        } else {
            ContentTransform(
                targetContentEnter = fadeIn(tween(durationMillis = 150, easing = EmphasizedDecel)),
                initialContentExit = slideOutVertically(
                    animationSpec = tween(durationMillis = DRILL_EXIT_MS, easing = EmphasizedAccel),
                    targetOffsetY = { h -> (h * 0.06f).toInt() }
                ) + fadeOut(tween(durationMillis = 110, easing = EmphasizedAccel)),
                sizeTransform = SizeTransform(clip = false)
            )
        }
    }

    fun directionalMonthSlide(forward: Boolean, reducedMotion: Boolean): ContentTransform {
        if (reducedMotion) {
            return ContentTransform(
                targetContentEnter = EnterTransition.None,
                initialContentExit = ExitTransition.None,
                sizeTransform = SizeTransform(clip = false)
            )
        }
        val sign = if (forward) 1 else -1
        return ContentTransform(
            targetContentEnter = slideInHorizontally(
                animationSpec = tween(durationMillis = MONTH_SLIDE_MS, easing = EmphasizedDecel),
                initialOffsetX = { w -> sign * (w * 0.16f).toInt() }
            ) + fadeIn(tween(durationMillis = 140, easing = EmphasizedDecel)),
            initialContentExit = slideOutHorizontally(
                animationSpec = tween(durationMillis = 140, easing = EmphasizedAccel),
                targetOffsetX = { w -> -sign * (w * 0.12f).toInt() }
            ) + fadeOut(tween(durationMillis = 100, easing = EmphasizedAccel)),
            sizeTransform = SizeTransform(clip = false)
        )
    }
}

@Composable
internal fun Modifier.tactilePressScale(
    interactionSource: InteractionSource,
    reducedMotion: Boolean,
    pressedScale: Float = 0.94f
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = if (reducedMotion) tween(0) else MotionTokens.TactileSpring,
        label = "tactilePressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Consumes pointer input at [PointerEventPass.Initial] and clears semantics while [active] is
 * false (e.g. during an exit transition), preventing double-taps, phantom deletes, or duplicate
 * saves on an already-dismissed pane.
 */
internal fun Modifier.blockInputWhenInactive(active: Boolean): Modifier =
    if (active) {
        this
    } else {
        this
            .clearAndSetSemantics {}
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                            .changes
                            .forEach { it.consume() }
                    }
                }
            }
    }

@Composable
internal fun OverlayTransitionHost(
    visible: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = MotionTokens.overlayEnter(reducedMotion),
        exit = MotionTokens.overlayExit(reducedMotion),
        modifier = modifier
    ) {
        val isActive = transition.targetState == EnterExitState.Visible
        CompositionLocalProvider(LocalScreenActive provides isActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .blockInputWhenInactive(isActive)
            ) {
                content()
            }
        }
    }
}
