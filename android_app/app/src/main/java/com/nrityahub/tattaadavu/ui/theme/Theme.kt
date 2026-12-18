package com.nrityahub.tattaadavu.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class NrityaExtendedColors(
    val goldAccent: Color,
    val goldSoftContainer: Color,
    val cardBorder: Color,
    val passColor: Color,
    val passContainer: Color,
    val retryColor: Color,
    val retryContainer: Color,
    val neutralColor: Color,
    val neutralContainer: Color,
    val headerMaroon: Color
)

val LocalNrityaColors = staticCompositionLocalOf {
    NrityaExtendedColors(
        goldAccent = AntiqueGold,
        goldSoftContainer = AntiqueGoldSoft,
        cardBorder = BorderSand,
        passColor = PassEmerald,
        passContainer = PassEmeraldBgLight,
        retryColor = RetryAmber,
        retryContainer = RetryAmberBgLight,
        neutralColor = NeutralSlate,
        neutralContainer = NeutralBgLight,
        headerMaroon = DeepMaroon
    )
}

private val LightColorScheme = lightColorScheme(
    primary = DeepMaroon,
    onPrimary = IvoryCard,
    primaryContainer = RoseMaroonSoft,
    onPrimaryContainer = DeepMaroonDarker,
    secondary = AntiqueGold,
    onSecondary = InkDark,
    secondaryContainer = AntiqueGoldSoft,
    onSecondaryContainer = InkDark,
    background = WarmCreamBg,
    onBackground = InkDark,
    surface = IvoryCard,
    onSurface = InkDark,
    surfaceVariant = WarmSandSurface,
    onSurfaceVariant = InkMuted,
    outline = BorderSand
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkMaroonPrimary,
    onPrimary = DarkRosewoodBg,
    primaryContainer = Color(0xFF561722),
    onPrimaryContainer = DarkInkLight,
    secondary = DarkAntiqueGold,
    onSecondary = DarkRosewoodBg,
    secondaryContainer = Color(0xFF3E3018),
    onSecondaryContainer = DarkInkLight,
    background = DarkRosewoodBg,
    onBackground = DarkInkLight,
    surface = DarkCardSurface,
    onSurface = DarkInkLight,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkInkMuted,
    outline = DarkBorderGold
)

private val NrityaTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 25.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun NrityaHubTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extended = if (darkTheme) {
        NrityaExtendedColors(
            goldAccent = DarkAntiqueGold,
            goldSoftContainer = Color(0xFF3A2D16),
            cardBorder = DarkBorderGold,
            passColor = Color(0xFF5AD094),
            passContainer = PassEmeraldBgDark,
            retryColor = Color(0xFFF3AD52),
            retryContainer = RetryAmberBgDark,
            neutralColor = Color(0xFFB3BCC7),
            neutralContainer = NeutralBgDark,
            headerMaroon = Color(0xFF4F101B)
        )
    } else {
        NrityaExtendedColors(
            goldAccent = AntiqueGold,
            goldSoftContainer = AntiqueGoldSoft,
            cardBorder = BorderSand,
            passColor = PassEmerald,
            passContainer = PassEmeraldBgLight,
            retryColor = RetryAmber,
            retryContainer = RetryAmberBgLight,
            neutralColor = NeutralSlate,
            neutralContainer = NeutralBgLight,
            headerMaroon = DeepMaroon
        )
    }

    CompositionLocalProvider(LocalNrityaColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NrityaTypography,
            content = content
        )
    }
}
