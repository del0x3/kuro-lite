package com.kuro.lite.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuro.lite.core.designsystem.theme.KuroColors

enum class KuroButtonStyle {
    Primary,
    Obsidian,
    Amber
}

@Composable
fun KuroTactileSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val haptics = LocalHapticFeedback.current
    val trackTop by animateColorAsState(
        targetValue = if (checked) KuroColors.Vermilion else Color(0xFF1A1A22),
        animationSpec = tween(220),
        label = "switch_track_top"
    )
    val trackBottom by animateColorAsState(
        targetValue = if (checked) KuroColors.VermilionDeep else Color(0xFF101015),
        animationSpec = tween(220),
        label = "switch_track_bottom"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) KuroColors.VermilionGlow.copy(alpha = 0.7f) else KuroColors.HairlineTop,
        animationSpec = tween(220),
        label = "switch_border"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 24.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "switch_thumb"
    )

    Box(
        modifier = modifier
            .width(52.dp)
            .height(29.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(trackTop, trackBottom)))
            .border(1.dp, borderColor, CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(23.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        if (checked) {
                            listOf(KuroColors.Washi, Color(0xFFDFDAD0))
                        } else {
                            listOf(Color(0xFF8B8882), Color(0xFF5D5B56))
                        }
                    )
                )
                .border(
                    0.8.dp,
                    if (checked) Color(0x66FFFFFF) else Color(0x28FFFFFF),
                    CircleShape
                )
        )
    }
}

@Composable
fun KuroTactileButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: KuroButtonStyle = KuroButtonStyle.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "btn_scale"
    )

    val fillBrush = when (style) {
        KuroButtonStyle.Primary -> Brush.verticalGradient(
            listOf(KuroColors.Vermilion, KuroColors.VermilionDeep)
        )
        KuroButtonStyle.Amber -> Brush.verticalGradient(
            listOf(KuroColors.Amber, Color(0xFFB58024))
        )
        KuroButtonStyle.Obsidian -> Brush.verticalGradient(
            listOf(Color(0xEE181820), Color(0xEE0F0F14))
        )
    }

    val borderBrush = when (style) {
        KuroButtonStyle.Primary -> Brush.verticalGradient(
            listOf(KuroColors.VermilionGlow.copy(alpha = 0.65f), KuroColors.VermilionDeep)
        )
        KuroButtonStyle.Amber -> Brush.verticalGradient(
            listOf(Color(0xFFF6C667), Color(0xFF9C6D1A))
        )
        KuroButtonStyle.Obsidian -> Brush.verticalGradient(
            listOf(KuroColors.InkBorderSoft, Color(0x12FFFFFF))
        )
    }

    val contentColor = when (style) {
        KuroButtonStyle.Primary -> KuroColors.Washi
        KuroButtonStyle.Amber -> KuroColors.ObsidianDeep
        KuroButtonStyle.Obsidian -> KuroColors.Washi
    }

    Box(
        modifier = modifier
            .scale(scale)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(14.dp))
            .background(fillBrush)
            .border(1.dp, borderBrush, RoundedCornerShape(14.dp))
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = contentColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp
            )
        }
    }
}
