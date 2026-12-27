package com.example.ui.theme

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Material 3 Expressive-inspired motion physics tokens for ALG DEAD.
 *
 * Splits springs into:
 * - Spatial specs (slightly underdamped, organic bounce) for position, scale, and shape morphing.
 * - Effects specs (critically damped, zero overshoot) for alpha, color, and glow shifts.
 */
object MotionTokens {
    /** Elastic spatial spring for sliding nav pill, card transitions, and indicator morphing. */
    val SpatialSpring = spring<Float>(
        dampingRatio = 0.68f,
        stiffness = 380f
    )

    val SpatialDpSpring = spring<androidx.compose.ui.unit.Dp>(
        dampingRatio = 0.66f,
        stiffness = 390f
    )

    val SpatialIntOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.78f,
        stiffness = 360f
    )

    /** Expressive playful bounce for bookmark pops, badges, and FAB reveals. */
    val BouncySpring = spring<Float>(
        dampingRatio = 0.52f,
        stiffness = 460f
    )

    /** Crisp low-overshoot spring for tactile press-scale micro-interactions. */
    val SnappyPressSpring = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = 540f
    )

    /** Critically damped effect tween for alpha fades and color transitions (no overshoot). */
    fun <T> effectsTween(durationMs: Int = 220): TweenSpec<T> = tween(
        durationMillis = durationMs,
        easing = FastOutSlowInEasing
    )
}

/**
 * Applies a tactile spring press-scale micro-interaction paired with an existing
 * [MutableInteractionSource] so standard Material ripple indication stays intact.
 */
fun Modifier.cinemaPressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.955f,
    enableHaptics: Boolean = false
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current

    LaunchedEffect(pressed) {
        if (pressed && enableHaptics) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = MotionTokens.SnappyPressSpring,
        label = "cinemaPressScale"
    )

    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Choreographed entrance animation (fade + gentle upward slide + subtle scale-in)
 * that plays once on initial composition. Stagger delay is capped so long lists stay responsive.
 */
fun Modifier.staggeredEntrance(
    index: Int,
    stepDelayMs: Long = 38L,
    maxDelayMs: Long = 260L,
    initialOffsetY: Float = 36f
): Modifier = composed {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        val delayMs = (index * stepDelayMs).coerceAtMost(maxDelayMs)
        if (delayMs > 0L) delay(delayMs)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 320f)
        )
    }

    this.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * initialOffsetY
        val s = 0.96f + (0.04f * p)
        scaleX = s
        scaleY = s
    }
}

/**
 * Expressive pop micro-interaction that fires a playful spring bounce whenever [triggerKey] changes.
 */
fun Modifier.popOnToggle(triggerKey: Any?): Modifier = composed {
    val scale = remember { Animatable(1f) }
    var isFirst by remember { mutableStateOf(true) }

    LaunchedEffect(triggerKey) {
        if (isFirst) {
            isFirst = false
            return@LaunchedEffect
        }
        scale.snapTo(0.82f)
        scale.animateTo(1f, animationSpec = MotionTokens.BouncySpring)
    }

    this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/**
 * Lightweight static ambient radial glow rendered behind the top app bar and hero area.
 * Zero ongoing GPU frame redraws while preserving subtle cinematic depth.
 */
@Composable
fun AmbientAuroraBackdrop(
    isDarkMode: Boolean,
    modifier: Modifier = Modifier
) {
    val glowAlpha = if (isDarkMode) 0.14f else 0.06f
    val glowBrush = remember(isDarkMode) {
        Brush.radialGradient(
            colors = listOf(
                CrimsonPrimary.copy(alpha = glowAlpha),
                ImdbGold.copy(alpha = glowAlpha * 0.22f),
                Color.Transparent
            ),
            center = Offset(x = 540f, y = 40f),
            radius = 740f
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(260.dp)
            .background(glowBrush)
    )
}
