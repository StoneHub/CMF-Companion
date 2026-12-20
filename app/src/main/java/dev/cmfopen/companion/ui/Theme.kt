package dev.cmfopen.companion.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The design system, taken from the README banner (.github/assets/banner-*.svg): black or paper,
 * ink, a faint dot grid, monospace captions and one red dot.
 *
 * Rules the screens follow:
 *  - Material's "primary" is ink, so every stock control (switch, button, field, chip) is
 *    monochrome without being told.
 *  - [Accent] is opt-in and means one of two things: the watch link is live, or this is the one
 *    action the screen is waiting for.
 *  - Containers are square with a 1dp hairline (outlineVariant, the banner's grid colour).
 *    Controls are round, like the dots.
 */

/** Nothing red, the banner's last dot. */
val Accent = Color(0xFFD71921)
val OnAccent = Color.White

private val Dark = darkColorScheme(
    primary = Color.White, onPrimary = Color.Black,
    primaryContainer = Color(0xFF1C1C1C), onPrimaryContainer = Color.White,
    inversePrimary = Color.Black,
    secondary = Color.White, onSecondary = Color.Black,
    secondaryContainer = Color.White, onSecondaryContainer = Color.Black,
    tertiary = Color.White, onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF1C1C1C), onTertiaryContainer = Color.White,
    background = Color.Black, onBackground = Color.White,
    surface = Color(0xFF0A0A0A), onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1C), onSurfaceVariant = Color(0xFFA6A6A6),
    surfaceTint = Color.White,
    inverseSurface = Color.White, inverseOnSurface = Color.Black,
    // Lighter than the accent: red text on black needs more contrast than a red dot does.
    error = Color(0xFFFF5C63), onError = Color.Black,
    errorContainer = Color(0xFF3A0A0D), onErrorContainer = Color(0xFFFFB3B6),
    outline = Color(0xFF5C5C5C), outlineVariant = Color(0xFF2A2A2A),
    scrim = Color.Black,
    surfaceBright = Color(0xFF1C1C1C), surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF0A0A0A),
    surfaceContainer = Color(0xFF111111), surfaceContainerHigh = Color(0xFF161616),
    surfaceContainerHighest = Color(0xFF1C1C1C),
)

private val Light = lightColorScheme(
    primary = Color.Black, onPrimary = Color.White,
    primaryContainer = Color(0xFFEBEBEB), onPrimaryContainer = Color.Black,
    inversePrimary = Color.White,
    secondary = Color.Black, onSecondary = Color.White,
    secondaryContainer = Color.Black, onSecondaryContainer = Color.White,
    tertiary = Color.Black, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEBEBEB), onTertiaryContainer = Color.Black,
    background = Color(0xFFF5F5F5), onBackground = Color.Black,
    surface = Color.White, onSurface = Color.Black,
    surfaceVariant = Color(0xFFEBEBEB), onSurfaceVariant = Color(0xFF5A5A5A),
    surfaceTint = Color.Black,
    inverseSurface = Color.Black, inverseOnSurface = Color.White,
    error = Color(0xFFB3141B), onError = Color.White,
    errorContainer = Color(0xFFFBE3E4), onErrorContainer = Color(0xFF5C0A0E),
    outline = Color(0xFF8A8A8A), outlineVariant = Color(0xFFDADADA),
    scrim = Color.Black,
    surfaceBright = Color.White, surfaceDim = Color(0xFFEBEBEB),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFEBEBEB),
)

private val Mono = FontFamily.Monospace

// Body text stays in the system sans for reading; every label is monospace, like the banner caption.
private val Type = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
        titleLarge = titleLarge.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
        titleMedium = titleMedium.copy(letterSpacing = 0.sp),
        labelLarge = labelLarge.copy(fontFamily = Mono, fontSize = 13.sp, letterSpacing = 1.sp),
        labelMedium = labelMedium.copy(fontFamily = Mono, fontSize = 12.sp, letterSpacing = 1.sp),
        labelSmall = labelSmall.copy(fontFamily = Mono, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 1.5.sp),
    )
}

private val Sharp = Shapes(
    extraSmall = RoundedCornerShape(2.dp),
    small = RoundedCornerShape(2.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(4.dp),
    extraLarge = RoundedCornerShape(6.dp),
)

@Composable
fun CompanionTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, shapes = Sharp, content = content)
}
