package com.wealthorbit.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF10211C)
private val Slate = Color(0xFF3D524B)
private val Mist = Color(0xFFF3F6F4)
private val Paper = Color(0xFFFFFFFF)
private val Pine = Color(0xFF0C6B52)

val UpGreen = Color(0xFF0B8F5A)
val DownRed = Color(0xFFD23B3B)
val UpWash = Color(0xFFE5F7EE)
val DownWash = Color(0xFFFDECEC)

data class MarketColors(
    val up: Color,
    val down: Color,
    val upWash: Color,
    val downWash: Color,
)

val LocalMarketColors = staticCompositionLocalOf {
    MarketColors(UpGreen, DownRed, UpWash, DownWash)
}

private val LightColors = lightColorScheme(
    primary = Pine,
    onPrimary = Color(0xFFF4FFFB),
    secondary = Slate,
    onSecondary = Color.White,
    background = Mist,
    surface = Paper,
    onBackground = Ink,
    onSurface = Ink,
    onSurfaceVariant = Slate,
    outline = Color(0xFFE4ECE8),
    primaryContainer = Color(0xFFE7F6EF),
    onPrimaryContainer = Pine,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6BC4B0),
    onPrimary = Color(0xFF06241D),
    secondary = Color(0xFFB7C2CE),
    background = Color(0xFF0C1117),
    surface = Color(0xFF151B23),
    onBackground = Color(0xFFE8EEF4),
    onSurface = Color(0xFFE8EEF4),
    onSurfaceVariant = Color(0xFFA8B3C0),
    outline = Color(0xFF3A4554),
)

private const val COMPACT_WIDTH_DP = 360

private fun appTypography(compact: Boolean): Typography {
    return if (compact) {
        Typography(
            headlineSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                letterSpacing = (-0.3).sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            ),
            bodyLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
            ),
            bodyMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            ),
            bodySmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
            ),
            labelLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
            ),
        )
    } else {
        Typography(
            headlineSmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 26.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.4).sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            ),
            bodyLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
            ),
            bodyMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
            bodySmall = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
            ),
            labelLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
            ),
        )
    }
}

@Composable
fun WealthOrbitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val widthDp = LocalConfiguration.current.screenWidthDp
    val typography = remember(widthDp) {
        appTypography(compact = widthDp < COMPACT_WIDTH_DP)
    }
    val market = if (darkTheme) {
        MarketColors(Color(0xFF6BC4B0), Color(0xFFFF8A80), Color(0xFF16352C), Color(0xFF3A1C1C))
    } else {
        MarketColors(UpGreen, DownRed, UpWash, DownWash)
    }
    CompositionLocalProvider(LocalMarketColors provides market) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = typography,
            content = content,
        )
    }
}
