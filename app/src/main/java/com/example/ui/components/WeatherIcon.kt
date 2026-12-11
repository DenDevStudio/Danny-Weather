package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.SkyType
import com.example.data.model.WeatherCondition
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WeatherIcon(
    condition: WeatherCondition,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    tintOverride: Color? = null,
    animate: Boolean = size >= 48.dp,
    refreshTrigger: Int = 0
) {
    val density = LocalDensity.current
    val floatOffsetPx = with(density) { 3.5.dp.toPx() }
    val dropTravelPx = with(density) { 10.dp.toPx() }
    val dropOvershootPx = with(density) { 3.dp.toPx() }

    // GPU-only Animatables for the refresh spring pop ("вискакування")
    val popAlpha = remember { Animatable(1f) }
    val popScale = remember { Animatable(1f) }
    val rayScale = remember { Animatable(1f) }
    val rayRotation = remember { Animatable(0f) }
    val rayAlpha = remember { Animatable(1f) }
    val dropAlphas = remember { List(3) { Animatable(1f) } }
    val dropOffsetsY = remember { List(3) { Animatable(0f) } }
    val dropScales = remember { List(3) { Animatable(1f) } }
    val boltAlpha = remember { Animatable(1f) }
    val boltScale = remember { Animatable(1f) }

    if (animate) {
        LaunchedEffect(refreshTrigger) {
            if (refreshTrigger <= 0) return@LaunchedEffect

            // Initial pre-pop state (GPU-only properties)
            popAlpha.snapTo(0f)
            popScale.snapTo(0.76f)
            rayScale.snapTo(0.72f)
            rayRotation.snapTo(-18f)
            rayAlpha.snapTo(0f)
            for (i in 0 until 3) {
                dropAlphas[i].snapTo(0f)
                dropOffsetsY[i].snapTo(-dropTravelPx)
                dropScales[i].snapTo(0.65f)
            }
            boltAlpha.snapTo(0f)
            boltScale.snapTo(0.72f)

            // 1. Main icon fade in (0 -> 1) + overshoot to 1.15 -> spring settle back to 1.0
            launch {
                popAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 280, easing = AppleMotion.EaseOut)
                )
            }
            launch {
                popScale.animateTo(
                    targetValue = 1.15f,
                    animationSpec = tween(durationMillis = 210, easing = AppleMotion.EaseOut)
                )
                popScale.animateTo(
                    targetValue = 1.0f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 310f)
                )
            }

            // 2. Sun rays expand outward with a gentle delay and spring back into place
            launch {
                delay(75L)
                launch {
                    rayAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 220, easing = AppleMotion.EaseOut)
                    )
                }
                launch {
                    rayScale.animateTo(
                        targetValue = 1.26f,
                        animationSpec = tween(durationMillis = 230, easing = AppleMotion.EaseOut)
                    )
                    rayScale.animateTo(
                        targetValue = 1.0f,
                        animationSpec = spring(dampingRatio = 0.64f, stiffness = 270f)
                    )
                }
                launch {
                    rayRotation.animateTo(
                        targetValue = 10f,
                        animationSpec = tween(durationMillis = 230, easing = AppleMotion.EaseOut)
                    )
                    rayRotation.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 260f)
                    )
                }
            }

            // 3. Raindrops / snowflakes softly fade in and settle into place staggered
            for (i in 0 until 3) {
                launch {
                    delay(85L + i * 65L)
                    launch {
                        dropAlphas[i].animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 220, easing = AppleMotion.EaseOut)
                        )
                    }
                    launch {
                        dropScales[i].animateTo(
                            targetValue = 1.14f,
                            animationSpec = tween(durationMillis = 160, easing = AppleMotion.EaseOut)
                        )
                        dropScales[i].animateTo(
                            targetValue = 1.0f,
                            animationSpec = spring(dampingRatio = 0.65f, stiffness = 340f)
                        )
                    }
                    launch {
                        dropOffsetsY[i].animateTo(
                            targetValue = dropOvershootPx,
                            animationSpec = tween(durationMillis = 190, easing = AppleMotion.EaseOut)
                        )
                        dropOffsetsY[i].animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.66f, stiffness = 320f)
                        )
                    }
                }
            }

            // 4. Lightning bolt pop for storms
            launch {
                delay(110L)
                launch {
                    boltAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 200, easing = AppleMotion.EaseOut)
                    )
                }
                launch {
                    boltScale.animateTo(
                        targetValue = 1.18f,
                        animationSpec = tween(durationMillis = 180, easing = AppleMotion.EaseOut)
                    )
                    boltScale.animateTo(
                        targetValue = 1.0f,
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 320f)
                    )
                }
            }
        }
    }

    val heroAnimModifier = if (animate) {
        val infiniteTransition = rememberInfiniteTransition(label = "heroWeatherIconFloat")
        val bobY by infiniteTransition.animateFloat(
            initialValue = -floatOffsetPx,
            targetValue = floatOffsetPx,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3200, easing = AppleMotion.EaseInOut),
                repeatMode = RepeatMode.Reverse
            ),
            label = "heroFloatY"
        )
        val breatheScale by infiniteTransition.animateFloat(
            initialValue = 0.975f,
            targetValue = 1.035f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = AppleMotion.EaseInOut),
                repeatMode = RepeatMode.Reverse
            ),
            label = "heroBreatheScale"
        )
        Modifier.graphicsLayer {
            val combinedScale = breatheScale * popScale.value
            translationY = bobY
            scaleX = combinedScale
            scaleY = combinedScale
            alpha = popAlpha.value
        }
    } else {
        Modifier
    }

    AnimatedContent(
        targetState = condition.skyType,
        transitionSpec = {
            (fadeIn(tween(300, easing = AppleMotion.EaseOut)) +
                scaleIn(tween(320, easing = AppleMotion.EaseOut), initialScale = 0.84f))
                .togetherWith(
                    fadeOut(tween(180, easing = AppleMotion.EaseInOut)) +
                        scaleOut(tween(180, easing = AppleMotion.EaseInOut), targetScale = 0.88f)
                )
        },
        label = "weatherIconTransition",
        modifier = modifier.then(heroAnimModifier)
    ) { sky ->
        if (animate && tintOverride == null) {
            HeroWeatherGlyph(
                sky = sky,
                size = size,
                contentDescription = condition.nameUk,
                rayScale = { rayScale.value },
                rayRotation = { rayRotation.value },
                rayAlpha = { rayAlpha.value },
                dropAlpha = { idx -> dropAlphas[idx].value },
                dropOffsetY = { idx -> dropOffsetsY[idx].value },
                dropScale = { idx -> dropScales[idx].value },
                boltAlpha = { boltAlpha.value },
                boltScale = { boltScale.value }
            )
        } else {
            val (icon, baseColor) = when (sky) {
                SkyType.CLEAR_DAY -> Icons.Rounded.WbSunny to Color(0xFFFFB300)
                SkyType.CLEAR_NIGHT -> Icons.Rounded.NightlightRound to Color(0xFFFDE047)
                SkyType.PARTLY_CLOUDY_DAY -> Icons.Rounded.WbCloudy to Color(0xFFFFD54F)
                SkyType.PARTLY_CLOUDY_NIGHT -> Icons.Rounded.Cloud to Color(0xFFCBD5E1)
                SkyType.OVERCAST -> Icons.Rounded.Cloud to Color(0xFF94A3B8)
                SkyType.FOG -> Icons.Rounded.Air to Color(0xFFA1A1AA)
                SkyType.RAIN -> Icons.Rounded.WaterDrop to Color(0xFF38BDF8)
                SkyType.HEAVY_RAIN -> Icons.Rounded.Thunderstorm to Color(0xFF0284C7)
                SkyType.SNOW -> Icons.Rounded.AcUnit to Color(0xFFE2E8F0)
                SkyType.THUNDERSTORM -> Icons.Rounded.Bolt to Color(0xFFFBBF24)
            }
            val smoothTint by animateColorAsState(
                targetValue = tintOverride ?: baseColor,
                animationSpec = tween(durationMillis = 420, easing = AppleMotion.EaseInOut),
                label = "weatherIconTint"
            )

            Icon(
                imageVector = icon,
                contentDescription = condition.nameUk,
                tint = smoothTint,
                modifier = Modifier.size(size)
            )
        }
    }
}

/**
 * Multi-layered Hero Weather Icon where Sun rays, Raindrops, Snowflakes, and Lightning bolts
 * live in separate GPU `graphicsLayer` nodes for 60/120 FPS transform + opacity spring animations.
 */
@Composable
private fun HeroWeatherGlyph(
    sky: SkyType,
    size: Dp,
    contentDescription: String,
    rayScale: () -> Float,
    rayRotation: () -> Float,
    rayAlpha: () -> Float,
    dropAlpha: (Int) -> Float,
    dropOffsetY: (Int) -> Float,
    dropScale: (Int) -> Float,
    boltAlpha: () -> Float,
    boltScale: () -> Float
) {
    when (sky) {
        SkyType.CLEAR_DAY -> {
            HeroSunDiscWithRays(
                size = size,
                rayScale = rayScale,
                rayRotation = rayRotation,
                rayAlpha = rayAlpha
            )
        }

        SkyType.PARTLY_CLOUDY_DAY -> {
            Box(
                modifier = Modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                HeroSunDiscWithRays(
                    size = size * 0.60f,
                    rayScale = rayScale,
                    rayRotation = rayRotation,
                    rayAlpha = rayAlpha,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-size * 0.04f), y = size * 0.04f)
                )
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = contentDescription,
                    tint = Color(0xFFF8FAFC),
                    modifier = Modifier
                        .size(size * 0.78f)
                        .align(Alignment.BottomStart)
                )
            }
        }

        SkyType.RAIN, SkyType.HEAVY_RAIN -> {
            val isHeavy = sky == SkyType.HEAVY_RAIN
            val cloudTint = if (isHeavy) Color(0xFFCBD5E1) else Color(0xFFF1F5F9)
            val dropTint = if (isHeavy) Color(0xFF0EA5E9) else Color(0xFF38BDF8)
            Box(
                modifier = Modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = contentDescription,
                    tint = cloudTint,
                    modifier = Modifier
                        .size(size * 0.74f)
                        .align(Alignment.TopCenter)
                )
                val dropXOffsets = listOf(-0.20f, 0.0f, 0.20f)
                val dropYOffsets = listOf(0.24f, 0.30f, 0.24f)
                for (i in 0 until 3) {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = dropTint,
                        modifier = Modifier
                            .size(size * (if (isHeavy) 0.24f else 0.21f))
                            .align(Alignment.Center)
                            .offset(x = size * dropXOffsets[i], y = size * dropYOffsets[i])
                            .graphicsLayer {
                                val s = dropScale(i)
                                alpha = dropAlpha(i)
                                translationY = dropOffsetY(i)
                                scaleX = s
                                scaleY = s
                            }
                    )
                }
            }
        }

        SkyType.THUNDERSTORM -> {
            Box(
                modifier = Modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = contentDescription,
                    tint = Color(0xFF94A3B8),
                    modifier = Modifier
                        .size(size * 0.74f)
                        .align(Alignment.TopCenter)
                )
                Icon(
                    imageVector = Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier
                        .size(size * 0.19f)
                        .align(Alignment.Center)
                        .offset(x = (-size * 0.22f), y = size * 0.24f)
                        .graphicsLayer {
                            val s = dropScale(0)
                            alpha = dropAlpha(0)
                            translationY = dropOffsetY(0)
                            scaleX = s
                            scaleY = s
                        }
                )
                Icon(
                    imageVector = Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier
                        .size(size * 0.19f)
                        .align(Alignment.Center)
                        .offset(x = size * 0.22f, y = size * 0.24f)
                        .graphicsLayer {
                            val s = dropScale(2)
                            alpha = dropAlpha(2)
                            translationY = dropOffsetY(2)
                            scaleX = s
                            scaleY = s
                        }
                )
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier
                        .size(size * 0.36f)
                        .align(Alignment.BottomCenter)
                        .offset(y = (-size * 0.02f))
                        .graphicsLayer {
                            val s = boltScale()
                            alpha = boltAlpha()
                            scaleX = s
                            scaleY = s
                        }
                )
            }
        }

        SkyType.SNOW -> {
            Box(
                modifier = Modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = contentDescription,
                    tint = Color(0xFFE2E8F0),
                    modifier = Modifier
                        .size(size * 0.74f)
                        .align(Alignment.TopCenter)
                )
                val flakeXOffsets = listOf(-0.21f, 0.0f, 0.21f)
                val flakeYOffsets = listOf(0.24f, 0.31f, 0.24f)
                for (i in 0 until 3) {
                    Icon(
                        imageVector = Icons.Rounded.AcUnit,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier
                            .size(size * 0.21f)
                            .align(Alignment.Center)
                            .offset(x = size * flakeXOffsets[i], y = size * flakeYOffsets[i])
                            .graphicsLayer {
                                val s = dropScale(i)
                                alpha = dropAlpha(i)
                                translationY = dropOffsetY(i)
                                scaleX = s
                                scaleY = s
                            }
                    )
                }
            }
        }

        SkyType.PARTLY_CLOUDY_NIGHT -> {
            Box(
                modifier = Modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.NightlightRound,
                    contentDescription = null,
                    tint = Color(0xFFFDE047),
                    modifier = Modifier
                        .size(size * 0.52f)
                        .align(Alignment.TopEnd)
                        .offset(x = (-size * 0.04f), y = size * 0.04f)
                )
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = contentDescription,
                    tint = Color(0xFFCBD5E1),
                    modifier = Modifier
                        .size(size * 0.76f)
                        .align(Alignment.BottomStart)
                )
            }
        }

        SkyType.CLEAR_NIGHT -> {
            Icon(
                imageVector = Icons.Rounded.NightlightRound,
                contentDescription = contentDescription,
                tint = Color(0xFFFDE047),
                modifier = Modifier.size(size * 0.88f)
            )
        }

        SkyType.OVERCAST -> {
            Icon(
                imageVector = Icons.Rounded.Cloud,
                contentDescription = contentDescription,
                tint = Color(0xFF94A3B8),
                modifier = Modifier.size(size * 0.92f)
            )
        }

        SkyType.FOG -> {
            Icon(
                imageVector = Icons.Rounded.Air,
                contentDescription = contentDescription,
                tint = Color(0xFFA1A1AA),
                modifier = Modifier.size(size * 0.88f)
            )
        }
    }
}

@Composable
private fun HeroSunDiscWithRays(
    size: Dp,
    rayScale: () -> Float,
    rayRotation: () -> Float,
    rayAlpha: () -> Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Layer 1: GPU-transformed sun rays
        Canvas(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    val s = rayScale()
                    scaleX = s
                    scaleY = s
                    rotationZ = rayRotation()
                    alpha = rayAlpha()
                }
        ) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = this.size.minDimension / 2f
            val innerR = radius * 0.62f
            val outerR = radius * 0.90f
            val strokeW = radius * 0.13f

            for (i in 0 until 8) {
                val angleRad = (i * 45.0) * (PI / 180.0)
                val cosA = cos(angleRad).toFloat()
                val sinA = sin(angleRad).toFloat()
                drawLine(
                    color = Color(0xFFFFCA28),
                    start = Offset(center.x + innerR * cosA, center.y + innerR * sinA),
                    end = Offset(center.x + outerR * cosA, center.y + outerR * sinA),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }

        // Layer 2: Sun core disc
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val coreRadius = (this.size.minDimension / 2f) * 0.45f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE082),
                        Color(0xFFFFB300)
                    ),
                    center = Offset(center.x - coreRadius * 0.2f, center.y - coreRadius * 0.2f),
                    radius = coreRadius * 1.4f
                ),
                radius = coreRadius,
                center = center
            )
        }
    }
}
