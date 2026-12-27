package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.DisplayLatinFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Brief (~1.35s) Netflix-inspired kinetic brand intro on cold launch.
 * Scales crimson wordmark cleanly with a subtle horizontal light sweep, then dissolves into Home.
 */
@Composable
fun NetflixIntroOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val wordScale = remember { Animatable(0.76f) }
    val wordAlpha = remember { Animatable(0f) }
    val sweepX = remember { Animatable(-1.2f) }
    val barWidth = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            wordAlpha.animateTo(1f, animationSpec = tween(260, easing = FastOutSlowInEasing))
        }
        launch {
            wordScale.animateTo(
                targetValue = 1.0f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 240f)
            )
        }
        delay(120L)
        launch {
            barWidth.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        }
        launch {
            sweepX.animateTo(1.4f, animationSpec = tween(680, easing = FastOutSlowInEasing))
        }
        delay(780L)
        launch {
            wordScale.animateTo(1.18f, animationSpec = tween(360, easing = FastOutLinearInEasing))
        }
        overlayAlpha.animateTo(0f, animationSpec = tween(360, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha.value }
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        // Subtle crimson ambient halo behind the wordmark
        Box(
            modifier = Modifier
                .size(280.dp)
                .graphicsLayer {
                    scaleX = 0.9f + (wordScale.value * 0.25f)
                    scaleY = 0.55f + (wordScale.value * 0.15f)
                    alpha = wordAlpha.value * 0.34f
                }
                .background(
                    Brush.radialGradient(
                        listOf(CrimsonPrimary, Color.Transparent)
                    )
                )
        )

        // Kinetic light sweep ribbon
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .graphicsLayer {
                    translationX = sweepX.value * 480f
                    alpha = wordAlpha.value * 0.18f
                }
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            CrimsonGlow,
                            Color.White.copy(alpha = 0.75f),
                            CrimsonPrimary,
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                scaleX = wordScale.value
                scaleY = wordScale.value
                alpha = wordAlpha.value
            }
        ) {
            Text(
                text = "ALG DEAD",
                style = TextStyle(
                    fontFamily = DisplayLatinFontFamily,
                    fontWeight = FontWeight.Black,
                    fontSize = 44.sp,
                    letterSpacing = 5.sp,
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFFFF303A), CrimsonPrimary, Color(0xFF99050D))
                    ),
                    shadow = Shadow(
                        color = CrimsonPrimary.copy(alpha = 0.65f),
                        offset = Offset(0f, 0f),
                        blurRadius = 32f
                    )
                )
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .width((136f * barWidth.value).dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, CrimsonPrimary, Color.White.copy(alpha = 0.9f), CrimsonPrimary, Color.Transparent)
                        )
                    )
            )
        }
    }
}
