package com.harpaz.pulsestride.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Typography

val WatchSafeInset = 20.dp

object PulseStrideColors {
    val primary = Color(0xFF94F990)
    val onPrimary = Color(0xFF00390A)
    val primaryContainer = Color(0xFF78DC77)
    val onPrimaryContainer = Color(0xFF006018)

    val secondary = Color(0xFFA8D1A1)
    val onSecondary = Color(0xFF143815)
    val secondaryContainer = Color(0xFF2B4F2A)
    val onSecondaryContainer = Color(0xFFC3EEBC)

    val tertiary = Color(0xFFFFB49E)
    val onTertiary = Color(0xFF512314)
    val tertiaryContainer = Color(0xFF7A4333)
    val onTertiaryContainer = Color(0xFFFFDBD1)

    val error = Color(0xFFFFB4AB)
    val onError = Color(0xFF690005)
    val errorContainer = Color(0xFF93000A)
    val onErrorContainer = Color(0xFFFFDAD6)

    val background = Color(0xFF0A1009)
    val onBackground = Color(0xFFDEE4D9)

    val surface = Color(0xFF0F150E)
    val surfaceContainerLow = Color(0xFF171D16)
    val surfaceContainer = Color(0xFF1B211A)
    val surfaceContainerHigh = Color(0xFF262C24)
    val surfaceContainerHighest = Color(0xFF30362E)
    val onSurface = Color(0xFFDEE4D9)
    val onSurfaceVariant = Color(0xFFBECAB9)

    val outline = Color(0xFF899484)
    val outlineVariant = Color(0xFF3F4A3C)
    val watchBezel = Color(0xFF141615)
}

private val WearColorPalette = Colors(
    primary = PulseStrideColors.primary,
    primaryVariant = PulseStrideColors.primaryContainer,
    secondary = PulseStrideColors.secondary,
    secondaryVariant = PulseStrideColors.secondaryContainer,
    background = PulseStrideColors.background,
    surface = PulseStrideColors.surface,
    error = PulseStrideColors.error,
    onPrimary = PulseStrideColors.onPrimary,
    onSecondary = PulseStrideColors.onSecondary,
    onBackground = PulseStrideColors.onBackground,
    onSurface = PulseStrideColors.onSurface,
    onSurfaceVariant = PulseStrideColors.onSurfaceVariant,
    onError = PulseStrideColors.onError,
)

private val DisplayFont = FontFamily.SansSerif
private val BodyFont = FontFamily.SansSerif
private val MonoFont = FontFamily.Monospace

private val WearTypography = Typography(
    display1 = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1).sp,
        fontFeatureSettings = "tnum",
    ),
    display2 = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    ),
    display3 = TextStyle(
        fontFamily = MonoFont,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
        fontFeatureSettings = "tnum",
    ),
    title1 = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.25).sp,
        fontFeatureSettings = "tnum",
    ),
    title2 = TextStyle(
        fontFamily = DisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        fontFeatureSettings = "tnum",
    ),
    title3 = TextStyle(
        fontFamily = BodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    body1 = TextStyle(
        fontFamily = BodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    body2 = TextStyle(
        fontFamily = MonoFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    button = TextStyle(
        fontFamily = BodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.25.sp,
        fontFeatureSettings = "tnum",
    ),
    caption1 = TextStyle(
        fontFamily = MonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    caption2 = TextStyle(
        fontFamily = BodyFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum",
    ),
)

@Composable
fun PulseStrideTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colors = WearColorPalette,
        typography = WearTypography,
        content = content,
    )
}
