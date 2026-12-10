package com.kuro.lite.feature.ritual.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kuro.lite.core.designsystem.theme.KuroColors
import com.kuro.lite.core.designsystem.theme.KuroTypography
import java.util.Locale

data class RitualKey(
    val label: String,
    val isReady: Boolean,
    val onClick: () -> Unit
)

@Composable
fun RitualCard(
    artResId: Int,
    icon: ImageVector,
    accentColor: Color,
    title: String,
    hour: Int,
    minute: Int,
    controlsEnabled: Boolean,
    onTimeClick: () -> Unit,
    keys: List<RitualKey>,
    statusLabel: String? = null,
    preScanAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val formatted = String.format(Locale.US, "%02d:%02d", hour, minute)
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .border(
                1.dp,
                Brush.verticalGradient(
                    listOf(KuroColors.InkBorderSoft, KuroColors.HairlineBottom)
                ),
                shape
            )
    ) {
        Image(
            painter = painterResource(id = artResId),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )

        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color(0xEB0A0A0E),
                        0.55f to Color(0xBA0A0A0E),
                        1.0f to Color(0x660A0A0E)
                    )
                )
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        1.0f to Color(0xC809090C)
                    )
                )
        )

        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    fontSize = 13.sp,
                    letterSpacing = 0.8.sp,
                    fontWeight = FontWeight.Medium,
                    color = KuroColors.Washi.copy(alpha = 0.9f)
                )
            }

            Text(
                text = formatted,
                style = KuroTypography.EditorialTime.copy(
                    fontSize = 48.sp,
                    color = KuroColors.Washi
                ),
                modifier = Modifier
                    .clickable(enabled = controlsEnabled, onClick = onTimeClick)
                    .padding(vertical = 2.dp)
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                keys.forEach { key ->
                    val keyAccent = if (key.isReady) KuroColors.Jade else KuroColors.Amber
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(13.dp))
                            .background(Color(0xC80B0B10))
                            .border(
                                1.dp,
                                keyAccent.copy(alpha = if (key.isReady) 0.35f else 0.50f),
                                RoundedCornerShape(13.dp)
                            )
                            .clickable(enabled = controlsEnabled, onClick = key.onClick)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(keyAccent, CircleShape)
                            )
                            Spacer(modifier = Modifier.width(9.dp))
                            Text(
                                text = key.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (key.isReady) KuroColors.Washi else KuroColors.Amber,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = KuroColors.Ash,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (statusLabel != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(KuroColors.JadeContainer)
                        .border(1.dp, KuroColors.Jade.copy(alpha = 0.40f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = KuroColors.Jade,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = statusLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = KuroColors.Jade
                    )
                }
            } else if (preScanAction != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0xC80B0B10))
                        .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(13.dp))
                        .clickable(enabled = controlsEnabled, onClick = preScanAction)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(9.dp))
                    Text(
                        text = "Отметить раньше · скан",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = accentColor,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = KuroColors.Ash,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
