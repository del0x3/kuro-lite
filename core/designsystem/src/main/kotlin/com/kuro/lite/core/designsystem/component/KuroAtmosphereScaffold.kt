package com.kuro.lite.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kuro.lite.core.designsystem.theme.KuroColors
import kotlin.math.PI
import kotlin.math.sin

private data class EmberSeed(
    val xFraction: Float,
    val phase: Float,
    val speed: Float,
    val radiusDp: Float,
    val driftDp: Float,
    val maxAlpha: Float
)

@Composable
fun KuroAtmosphereScaffold(
    accentColor: Color,
    modifier: Modifier = Modifier,
    applySystemBarsPadding: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(KuroColors.Obsidian)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.width * 0.95f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.14f),
                        accentColor.copy(alpha = 0.03f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, 0f),
                    radius = radius.coerceAtLeast(1f)
                )
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (applySystemBarsPadding) {
                        Modifier
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    } else {
                        Modifier
                    }
                ),
            content = content
        )
    }
}

@Composable
fun KuroFloatingEmbersCanvas(
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val seeds = remember {
        List(18) { index ->
            val f = index / 18f
            EmberSeed(
                xFraction = ((index * 37 + 13) % 100) / 100f,
                phase = (index * 0.17f) % 1f,
                speed = 0.7f + (index % 4) * 0.25f,
                radiusDp = 1.0f + (index % 3) * 0.55f,
                driftDp = 6f + (index % 5) * 3f,
                maxAlpha = 0.22f + (f * 0.26f)
            )
        }
    }

    val transition = rememberInfiniteTransition(label = "embers")
    val clock by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ember_clock"
    )

    Canvas(modifier = modifier) {
        seeds.forEach { seed ->
            val progress = (clock * seed.speed + seed.phase) % 1f
            val y = size.height * (1f - progress)
            val sway = sin(progress * 2f * PI + seed.phase * 6.28f).toFloat()
            val x = size.width * seed.xFraction + sway * seed.driftDp.dp.toPx()
            val envelope = sin(progress * PI).toFloat().coerceIn(0f, 1f)
            drawCircle(
                color = accentColor.copy(alpha = seed.maxAlpha * envelope),
                radius = seed.radiusDp.dp.toPx(),
                center = Offset(x, y)
            )
        }
    }
}
