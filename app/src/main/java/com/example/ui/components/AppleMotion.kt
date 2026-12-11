package com.example.ui.components

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Apple-inspired fluid spring physics & cubic-bezier curves tuned for 60/120 FPS.
 * All motion uses critically damped springs or silky iOS deceleration curves
 * combined with GPU-only graphicsLayer transforms.
 */
object AppleMotion {
    /** iOS UIView / SwiftUI fluid ease-out curve: fast takeoff, velvety deceleration. */
    val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** macOS / iOS standard ease-in-out curve for gradients, colors, and ambient morphs. */
    val EaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

    fun <T> fluidSpring(visibilityThreshold: T? = null) = spring(
        dampingRatio = 0.86f,
        stiffness = 380f,
        visibilityThreshold = visibilityThreshold
    )

    fun <T> snappySpring(visibilityThreshold: T? = null) = spring(
        dampingRatio = 0.80f,
        stiffness = 540f,
        visibilityThreshold = visibilityThreshold
    )

    fun <T> gentleSpring(visibilityThreshold: T? = null) = spring(
        dampingRatio = 0.90f,
        stiffness = 260f,
        visibilityThreshold = visibilityThreshold
    )

    fun <T> bouncyPillSpring(visibilityThreshold: T? = null) = spring(
        dampingRatio = 0.84f,
        stiffness = 430f,
        visibilityThreshold = visibilityThreshold
    )

    /** Smooth Apple-style directional tab transition (slide + subtle depth scale + fade). */
    fun tabTransitionSpec(forward: Boolean): ContentTransform {
        val enterSlideSpec = tween<IntOffset>(durationMillis = 340, easing = EaseOut)
        val exitSlideSpec = tween<IntOffset>(durationMillis = 280, easing = EaseOut)
        val enterFadeSpec = tween<Float>(durationMillis = 260, easing = EaseOut)
        val exitFadeSpec = tween<Float>(durationMillis = 190, easing = EaseInOut)
        val enterScaleSpec = tween<Float>(durationMillis = 340, easing = EaseOut)
        val exitScaleSpec = tween<Float>(durationMillis = 260, easing = EaseInOut)

        return if (forward) {
            (slideInHorizontally(enterSlideSpec) { it / 6 } +
                scaleIn(enterScaleSpec, initialScale = 0.965f) +
                fadeIn(enterFadeSpec))
                .togetherWith(
                    slideOutHorizontally(exitSlideSpec) { -it / 7 } +
                        scaleOut(exitScaleSpec, targetScale = 0.975f) +
                        fadeOut(exitFadeSpec)
                )
        } else {
            (slideInHorizontally(enterSlideSpec) { -it / 6 } +
                scaleIn(enterScaleSpec, initialScale = 0.965f) +
                fadeIn(enterFadeSpec))
                .togetherWith(
                    slideOutHorizontally(exitSlideSpec) { it / 7 } +
                        scaleOut(exitScaleSpec, targetScale = 0.975f) +
                        fadeOut(exitFadeSpec)
                )
        }
    }

    /** Silky iOS Weather vertical number / condition cross-glide. */
    fun metricSwapTransition(): ContentTransform {
        return (fadeIn(tween(260, easing = EaseOut)) +
            slideInVertically(tween(300, easing = EaseOut)) { it / 4 } +
            scaleIn(tween(300, easing = EaseOut), initialScale = 0.97f))
            .togetherWith(
                fadeOut(tween(180, easing = EaseInOut)) +
                    slideOutVertically(tween(220, easing = EaseInOut)) { -it / 4 } +
                    scaleOut(tween(220, easing = EaseInOut), targetScale = 0.97f)
            )
    }

    /** Clean crossfade + subtle scale for Loading / Error / Content state switches. */
    fun stateCrossfadeTransition(): ContentTransform {
        return (fadeIn(tween(340, easing = EaseOut)) +
            scaleIn(tween(360, easing = EaseOut), initialScale = 0.98f))
            .togetherWith(
                fadeOut(tween(220, easing = EaseInOut)) +
                    scaleOut(tween(220, easing = EaseInOut), targetScale = 0.985f)
            )
    }
}

/**
 * Tactile iOS press physics: smoothly compresses scale & dims slightly on touch down,
 * then springs cleanly back to rest on release without shifting layout bounds.
 */
fun Modifier.applePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.965f,
    pressedAlpha: Float = 0.90f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = AppleMotion.snappySpring(),
        label = "applePressScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) pressedAlpha else 1f,
        animationSpec = tween(durationMillis = 120, easing = AppleMotion.EaseOut),
        label = "applePressAlpha"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }
}

/**
 * One-shot GPU-accelerated staggered entrance animation matching iOS sheet & card reveals.
 */
fun Modifier.appleStaggeredEntrance(
    index: Int = 0,
    initialOffsetDp: Dp = 14.dp
): Modifier = composed {
    val offsetPx = with(LocalDensity.current) { initialOffsetDp.toPx() }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val delayMs = (index.coerceIn(0, 6) * 38L)
        if (delayMs > 0L) delay(delayMs)
        visible = true
    }

    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = AppleMotion.EaseOut),
        label = "staggerAlpha_$index"
    )
    val translationY by animateFloatAsState(
        targetValue = if (visible) 0f else offsetPx,
        animationSpec = AppleMotion.fluidSpring(),
        label = "staggerTranslation_$index"
    )
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.975f,
        animationSpec = AppleMotion.fluidSpring(),
        label = "staggerScale_$index"
    )

    this.graphicsLayer {
        this.alpha = alpha
        this.translationY = translationY
        this.scaleX = scale
        this.scaleY = scale
    }
}

/**
 * Tactile Apple clickable modifier with spring compression feedback and ripple.
 */
fun Modifier.appleTactileClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.965f,
    onClick: () -> Unit
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    this
        .applePressScale(interactionSource = interactionSource, pressedScale = pressedScale)
        .clickable(
            interactionSource = interactionSource,
            indication = androidx.compose.material3.ripple(),
            enabled = enabled,
            onClick = onClick
        )
}

/**
 * Wraps Dialog content in a silky Apple modal spring-scale + fade reveal.
 */
@Composable
fun AppleDialogReveal(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    val scale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.93f,
        animationSpec = AppleMotion.snappySpring(),
        label = "dialogScale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = AppleMotion.EaseOut),
        label = "dialogAlpha"
    )

    Box(
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        }
    ) {
        content()
    }
}
