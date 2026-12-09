package com.kuro.lite.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.kuro.lite.core.designsystem.theme.KuroColors

@Composable
fun BarcodeViewfinderOverlay(
    modifier: Modifier = Modifier,
    accentColor: Color = KuroColors.Vermilion
) {
    val transition = rememberInfiniteTransition(label = "laser_sweep")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_y"
    )
    val bracketAlpha by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bracket_glow"
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        val frameW = size.width * 0.78f
        val frameH = size.height * 0.58f
        val left = (size.width - frameW) / 2f
        val top = (size.height - frameH) / 2f
        val cornerRadius = 16.dp.toPx()

        drawRect(color = Color(0x99070709))

        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            blendMode = BlendMode.Clear
        )

        drawRoundRect(
            color = accentColor.copy(alpha = 0.24f),
            topLeft = Offset(left, top),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius),
            style = Stroke(width = 1.dp.toPx())
        )

        val bracketLen = 24.dp.toPx()
        val bracketStroke = 3.dp.toPx()
        val bracketColor = KuroColors.Washi.copy(alpha = bracketAlpha)

        drawLine(bracketColor, Offset(left, top + bracketLen), Offset(left, top), bracketStroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left + bracketLen, top), bracketStroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left + frameW - bracketLen, top), Offset(left + frameW, top), bracketStroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left + frameW, top), Offset(left + frameW, top + bracketLen), bracketStroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top + frameH - bracketLen), Offset(left, top + frameH), bracketStroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top + frameH), Offset(left + bracketLen, top + frameH), bracketStroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left + frameW - bracketLen, top + frameH), Offset(left + frameW, top + frameH), bracketStroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left + frameW, top + frameH - bracketLen), Offset(left + frameW, top + frameH), bracketStroke, StrokeCap.Round)

        val pad = 12.dp.toPx()
        val laserY = top + pad + (frameH - pad * 2f) * sweep
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    accentColor.copy(alpha = 0.34f),
                    Color.Transparent
                ),
                startY = laserY - 18.dp.toPx(),
                endY = laserY + 18.dp.toPx()
            ),
            topLeft = Offset(left + pad, laserY - 18.dp.toPx()),
            size = Size(frameW - pad * 2f, 36.dp.toPx())
        )
        drawLine(
            color = KuroColors.VermilionGlow,
            start = Offset(left + pad, laserY),
            end = Offset(left + frameW - pad, laserY),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
