package com.kuro.lite.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kuro.lite.core.designsystem.R

object KuroArtwork {
    val hero = R.drawable.art_kuro_hero
    val morning = R.drawable.art_morning_ritual
    val evening = R.drawable.art_evening_ritual
    val alarmEclipse = R.drawable.art_alarm_eclipse
}

object KuroColors {
    val ObsidianDeep = Color(0xFF070709)
    val Obsidian = Color(0xFF0A0A0D)
    val InkSurface = Color(0xFF121217)
    val InkElevated = Color(0xFF1A1A22)
    val InkWell = Color(0xFF0E0E13)
    val InkGlass = Color(0xCC111116)
    val InkBorderSoft = Color(0x2EFFFFFF)
    val HairlineTop = Color(0xFF2D2D38)
    val HairlineBottom = Color(0xFF1A1A22)
    val Washi = Color(0xFFF4F0E8)
    val Ash = Color(0xFFA09D96)
    val Mist = Color(0xFF6E6B65)
    val Vermilion = Color(0xFFD93829)
    val VermilionDeep = Color(0xFF9E2118)
    val VermilionGlow = Color(0xFFFF5245)
    val GoldMist = Color(0xFFD6B588)
    val Jade = Color(0xFF2EB872)
    val JadeContainer = Color(0xFF11291D)
    val Amber = Color(0xFFE5A93C)
    val AmberContainer = Color(0xFF2B2212)
    val VermilionContainer = Color(0xFF2C1312)
}

object KuroTypography {
    val EditorialDisplay = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Normal,
        letterSpacing = 1.2.sp,
        color = KuroColors.Washi
    )

    val EditorialTime = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Light,
        fontFeatureSettings = "tnum",
        letterSpacing = 1.sp,
        color = KuroColors.Washi
    )

    val Tabular = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontFeatureSettings = "tnum"
    )

    val MicroTracked = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 2.2.sp
    )

    val SectionLabel = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 2.0.sp,
        color = KuroColors.Ash
    )
}

private val KuroDarkColorScheme = darkColorScheme(
    primary = KuroColors.Vermilion,
    onPrimary = KuroColors.Washi,
    primaryContainer = KuroColors.VermilionContainer,
    onPrimaryContainer = KuroColors.Washi,
    secondary = KuroColors.Jade,
    onSecondary = KuroColors.Obsidian,
    secondaryContainer = KuroColors.JadeContainer,
    onSecondaryContainer = KuroColors.Jade,
    tertiary = KuroColors.Amber,
    onTertiary = KuroColors.Obsidian,
    tertiaryContainer = KuroColors.AmberContainer,
    onTertiaryContainer = KuroColors.Amber,
    background = KuroColors.Obsidian,
    onBackground = KuroColors.Washi,
    surface = KuroColors.InkSurface,
    onSurface = KuroColors.Washi,
    surfaceVariant = KuroColors.InkElevated,
    onSurfaceVariant = KuroColors.Ash,
    outline = KuroColors.HairlineTop,
    error = KuroColors.VermilionGlow,
    onError = KuroColors.Obsidian
)

private val KuroMaterialTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontSize = 24.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.8.sp,
        color = KuroColors.Washi
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = KuroColors.Washi
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = KuroColors.Ash
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        color = KuroColors.Ash
    )
)

@Composable
fun KuroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KuroDarkColorScheme,
        typography = KuroMaterialTypography,
        content = content
    )
}
