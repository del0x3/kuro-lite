package com.kuro.lite.core.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.kuro.lite.core.designsystem.theme.KuroColors

@Composable
fun KuroHankoSeal(
    isArmed: Boolean,
    isRinging: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "hanko_seal_pulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isRinging) 950 else 2800,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "hanko_seal_ring"
    )

    val ringColor = when {
        isRinging -> KuroColors.VermilionGlow
        isArmed -> KuroColors.Jade
        else -> KuroColors.Vermilion
    }

    Canvas(modifier = modifier) {
        val side = size.minDimension * 0.78f
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val corner = 12.dp.toPx()

        val expand = side * pulse * if (isRinging) 0.28f else 0.16f
        drawRoundRect(
            color = ringColor.copy(alpha = (1f - pulse) * if (isRinging) 0.55f else 0.25f),
            topLeft = Offset(left - expand / 2f, top - expand / 2f),
            size = Size(side + expand, side + expand),
            cornerRadius = CornerRadius(corner + expand * 0.25f, corner + expand * 0.25f),
            style = Stroke(width = 1.4.dp.toPx())
        )

        drawRoundRect(
            color = KuroColors.InkSurface,
            topLeft = Offset(left, top),
            size = Size(side, side),
            cornerRadius = CornerRadius(corner, corner)
        )

        drawRoundRect(
            color = ringColor.copy(alpha = 0.90f),
            topLeft = Offset(left, top),
            size = Size(side, side),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = 1.6.dp.toPx())
        )

        val inset = 3.5.dp.toPx()
        drawRoundRect(
            color = ringColor.copy(alpha = 0.28f),
            topLeft = Offset(left + inset, top + inset),
            size = Size(side - inset * 2f, side - inset * 2f),
            cornerRadius = CornerRadius((corner - inset).coerceAtLeast(2f), (corner - inset).coerceAtLeast(2f)),
            style = Stroke(width = 0.8.dp.toPx())
        )

        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = side * 0.28f
        val ink = KuroColors.Washi
        val strokePx = 1.9.dp.toPx()

        drawLine(
            color = ink,
            start = Offset(cx - r * 0.95f, cy - r * 0.55f),
            end = Offset(cx + r * 0.95f, cy - r * 0.55f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = ink.copy(alpha = 0.85f),
            start = Offset(cx - r * 0.72f, cy - r * 0.14f),
            end = Offset(cx + r * 0.72f, cy - r * 0.14f),
            strokeWidth = strokePx * 0.85f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = ink,
            start = Offset(cx - r * 0.45f, cy - r * 0.48f),
            end = Offset(cx - r * 0.52f, cy + r * 0.76f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = ink,
            start = Offset(cx + r * 0.45f, cy - r * 0.48f),
            end = Offset(cx + r * 0.52f, cy + r * 0.76f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = ringColor,
            radius = r * 0.17f,
            center = Offset(cx, cy + r * 0.34f)
        )
    }
}
