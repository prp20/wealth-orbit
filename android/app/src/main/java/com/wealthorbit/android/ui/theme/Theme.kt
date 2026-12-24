package com.wealthorbit.android.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wealthorbit.android.R

private val Ink = Color(0xFF10211C)
private val Slate = Color(0xFF3D524B)
private val Mist = Color(0xFFF2F5F3)
private val Paper = Color(0xFFFFFFFF)
private val Pine = Color(0xFF0C6B52)

val UpGreen = Color(0xFF0B8F5A)
val DownRed = Color(0xFFD23B3B)
val UpWash = Color(0xFFE5F7EE)
val DownWash = Color(0xFFFDECEC)

/** Bundled brand face. Static Manrope weights so API 24 devices render the same type. */
val BrandFont = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
    Font(R.font.manrope_extrabold, FontWeight.ExtraBold),
)

data class MarketColors(
    val up: Color,
    val down: Color,
    val upWash: Color,
    val downWash: Color,
)

val LocalMarketColors = staticCompositionLocalOf {
    MarketColors(UpGreen, DownRed, UpWash, DownWash)
}

/** Brand and allocation tones. Gain and loss stay in [MarketColors]. */
data class OrbitColors(
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color,
    val onHero: Color,
    val heroMuted: Color,
    val funds: Color,
    val stocks: Color,
    val other: Color,
    val warning: Color,
    val warningContainer: Color,
    val skeleton: Color,
    val skeletonHighlight: Color,
    val groupedSurface: Color,
)

val LocalOrbitColors = staticCompositionLocalOf {
    OrbitColors(
        heroStart = Color(0xFF07382C),
        heroMid = Color(0xFF0C6B52),
        heroEnd = Color(0xFF1A8F6C),
        onHero = Color(0xFFF4FFFB),
        heroMuted = Color(0xFFCDE9DE),
        funds = Color(0xFF0C6B52),
        stocks = Color(0xFF3E6FA8),
        other = Color(0xFF8C7A4E),
        warning = Color(0xFF7A5200),
        warningContainer = Color(0xFFFFF1CC),
        skeleton = Color(0xFFE3EAE6),
        skeletonHighlight = Color(0xFFF4F7F5),
        groupedSurface = Color(0xFFFFFFFF),
    )
}

/** Emphasized number styles for prices and portfolio totals. */
data class NumberStyles(
    val hero: TextStyle,
    val large: TextStyle,
    val medium: TextStyle,
    val small: TextStyle,
)

val LocalNumberStyles = staticCompositionLocalOf {
    NumberStyles(TextStyle.Default, TextStyle.Default, TextStyle.Default, TextStyle.Default)
}

object OrbitMotion {
    fun <T> spatial(): SpringSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMediumLow,
    )

    fun <T> effects(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium,
    )

    fun <T> press(): SpringSpec<T> = spring(
        dampingRatio = 0.62f,
        stiffness = Spring.StiffnessMedium,
    )

    const val ShortMillis = 180
    const val MediumMillis = 280
}

object OrbitShapes {
    val extraSmall = RoundedCornerShape(6.dp)
    val small = RoundedCornerShape(10.dp)
    val medium = RoundedCornerShape(16.dp)
    val large = RoundedCornerShape(22.dp)
    val extraLarge = RoundedCornerShape(28.dp)
    val pill = RoundedCornerShape(999.dp)

    fun segment(index: Int, count: Int, outer: Dp = 22.dp, inner: Dp = 4.dp): RoundedCornerShape {
        val top = if (index == 0) outer else inner
        val bottom = if (index == count - 1) outer else inner
        return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    }
}

private val AppShapes = Shapes(
    extraSmall = OrbitShapes.extraSmall,
    small = OrbitShapes.small,
    medium = OrbitShapes.medium,
    large = OrbitShapes.large,
    extraLarge = OrbitShapes.extraLarge,
)

private val LightColors = lightColorScheme(
    primary = Pine,
    onPrimary = Color(0xFFF4FFFB),
    primaryContainer = Color(0xFFCDEFE2),
    onPrimaryContainer = Color(0xFF06382B),
    secondary = Color(0xFF4A635A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE8E2),
    onSecondaryContainer = Color(0xFF1C332B),
    tertiary = Color(0xFF3E6FA8),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCE7F5),
    onTertiaryContainer = Color(0xFF173A63),
    background = Mist,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFE6EEEA),
    onSurfaceVariant = Slate,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FAF8),
    surfaceContainer = Color(0xFFEDF2EF),
    surfaceContainerHigh = Color(0xFFE5ECE8),
    surfaceContainerHighest = Color(0xFFDCE5E0),
    outline = Color(0xFFC9D6D0),
    outlineVariant = Color(0xFFE1E9E5),
    inverseSurface = Color(0xFF1E2B27),
    inverseOnSurface = Color(0xFFEEF4F1),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6BC4B0),
    onPrimary = Color(0xFF06241D),
    primaryContainer = Color(0xFF16473A),
    onPrimaryContainer = Color(0xFFC9F0E3),
    secondary = Color(0xFFB7C2CE),
    onSecondary = Color(0xFF1A232C),
    secondaryContainer = Color(0xFF24303B),
    onSecondaryContainer = Color(0xFFD7E0E8),
    tertiary = Color(0xFF9DBBE3),
    onTertiary = Color(0xFF102A48),
    tertiaryContainer = Color(0xFF223650),
    onTertiaryContainer = Color(0xFFD6E5F8),
    background = Color(0xFF0C1117),
    onBackground = Color(0xFFE8EEF4),
    surface = Color(0xFF151B23),
    onSurface = Color(0xFFE8EEF4),
    surfaceVariant = Color(0xFF1E2630),
    onSurfaceVariant = Color(0xFFA8B3C0),
    surfaceContainerLowest = Color(0xFF0A0E13),
    surfaceContainerLow = Color(0xFF121820),
    surfaceContainer = Color(0xFF18202A),
    surfaceContainerHigh = Color(0xFF1F2833),
    surfaceContainerHighest = Color(0xFF27313D),
    outline = Color(0xFF3A4554),
    outlineVariant = Color(0xFF26303C),
    inverseSurface = Color(0xFFE8EEF4),
    inverseOnSurface = Color(0xFF151B23),
)

private val LightOrbit = OrbitColors(
    heroStart = Color(0xFF07382C),
    heroMid = Color(0xFF0C6B52),
    heroEnd = Color(0xFF1A8F6C),
    onHero = Color(0xFFF4FFFB),
    heroMuted = Color(0xFFCDE9DE),
    funds = Color(0xFF0C6B52),
    stocks = Color(0xFF3E6FA8),
    other = Color(0xFF8C7A4E),
    warning = Color(0xFF7A5200),
    warningContainer = Color(0xFFFFF1CC),
    skeleton = Color(0xFFE3EAE6),
    skeletonHighlight = Color(0xFFF4F7F5),
    groupedSurface = Color(0xFFFFFFFF),
)

private val DarkOrbit = OrbitColors(
    heroStart = Color(0xFF062820),
    heroMid = Color(0xFF0B4A3A),
    heroEnd = Color(0xFF146B53),
    onHero = Color(0xFFF1FBF7),
    heroMuted = Color(0xFFB7DCCF),
    funds = Color(0xFF6BC4B0),
    stocks = Color(0xFF8FB3E0),
    other = Color(0xFFCDB57A),
    warning = Color(0xFFF2D38A),
    warningContainer = Color(0xFF3A2E12),
    skeleton = Color(0xFF1C242E),
    skeletonHighlight = Color(0xFF2A3440),
    groupedSurface = Color(0xFF151B23),
)

private const val COMPACT_WIDTH_DP = 360

private val tightLines = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private fun style(weight: FontWeight, size: Float, line: Float, tracking: Float = 0f) = TextStyle(
    fontFamily = BrandFont,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    lineHeightStyle = tightLines,
)

private fun appTypography(compact: Boolean): Typography {
    return if (compact) {
        Typography(
            displaySmall = style(FontWeight.ExtraBold, 30f, 34f, -0.8f),
            headlineLarge = style(FontWeight.Bold, 26f, 31f, -0.6f),
            headlineMedium = style(FontWeight.Bold, 22f, 27f, -0.4f),
            headlineSmall = style(FontWeight.Bold, 22f, 28f, -0.3f),
            titleLarge = style(FontWeight.Bold, 17f, 22f, -0.2f),
            titleMedium = style(FontWeight.SemiBold, 14f, 19f, -0.1f),
            titleSmall = style(FontWeight.SemiBold, 13f, 17f),
            bodyLarge = style(FontWeight.Medium, 14f, 19f),
            bodyMedium = style(FontWeight.Normal, 13f, 18f),
            bodySmall = style(FontWeight.Normal, 11f, 15f),
            labelLarge = style(FontWeight.Medium, 13f, 17f),
            labelMedium = style(FontWeight.SemiBold, 11f, 14f, 0.2f),
            labelSmall = style(FontWeight.SemiBold, 10f, 13f, 0.3f),
        )
    } else {
        Typography(
            displaySmall = style(FontWeight.ExtraBold, 36f, 41f, -1.0f),
            headlineLarge = style(FontWeight.Bold, 30f, 36f, -0.7f),
            headlineMedium = style(FontWeight.Bold, 26f, 31f, -0.5f),
            headlineSmall = style(FontWeight.Bold, 26f, 32f, -0.4f),
            titleLarge = style(FontWeight.Bold, 19f, 24f, -0.2f),
            titleMedium = style(FontWeight.SemiBold, 15f, 20f, -0.1f),
            titleSmall = style(FontWeight.SemiBold, 14f, 18f),
            bodyLarge = style(FontWeight.Medium, 16f, 22f),
            bodyMedium = style(FontWeight.Normal, 14f, 20f),
            bodySmall = style(FontWeight.Normal, 12f, 16f),
            labelLarge = style(FontWeight.Medium, 14f, 18f),
            labelMedium = style(FontWeight.SemiBold, 12f, 15f, 0.2f),
            labelSmall = style(FontWeight.SemiBold, 11f, 14f, 0.3f),
        )
    }
}

private fun numberStyles(compact: Boolean): NumberStyles {
    val tabular = "tnum"
    return if (compact) {
        NumberStyles(
            hero = style(FontWeight.ExtraBold, 30f, 34f, -0.9f).copy(fontFeatureSettings = tabular),
            large = style(FontWeight.Bold, 20f, 24f, -0.4f).copy(fontFeatureSettings = tabular),
            medium = style(FontWeight.Bold, 14f, 18f, -0.1f).copy(fontFeatureSettings = tabular),
            small = style(FontWeight.SemiBold, 11f, 14f).copy(fontFeatureSettings = tabular),
        )
    } else {
        NumberStyles(
            hero = style(FontWeight.ExtraBold, 36f, 41f, -1.1f).copy(fontFeatureSettings = tabular),
            large = style(FontWeight.Bold, 24f, 29f, -0.5f).copy(fontFeatureSettings = tabular),
            medium = style(FontWeight.Bold, 15f, 19f, -0.1f).copy(fontFeatureSettings = tabular),
            small = style(FontWeight.SemiBold, 12f, 15f).copy(fontFeatureSettings = tabular),
        )
    }
}

@Composable
fun WealthOrbitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val widthDp = LocalConfiguration.current.screenWidthDp
    val compact = widthDp < COMPACT_WIDTH_DP
    val typography = remember(compact) { appTypography(compact) }
    val numbers = remember(compact) { numberStyles(compact) }
    val market = if (darkTheme) {
        MarketColors(Color(0xFF5FD39A), Color(0xFFFF8A80), Color(0xFF143326), Color(0xFF3A1C1C))
    } else {
        MarketColors(UpGreen, DownRed, UpWash, DownWash)
    }
    CompositionLocalProvider(
        LocalMarketColors provides market,
        LocalOrbitColors provides if (darkTheme) DarkOrbit else LightOrbit,
        LocalNumberStyles provides numbers,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = typography,
            shapes = AppShapes,
            content = content,
        )
    }
}
