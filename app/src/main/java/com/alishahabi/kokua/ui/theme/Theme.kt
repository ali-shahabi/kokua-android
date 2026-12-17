package com.alishahabi.kokua.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.alishahabi.kokua.R

/** Vazirmatn (OFL) — excellent Latin + Persian/Arabic script coverage. */
val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

@Immutable
data class KokuaPalette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceStrong: Color,
    val card: Color,
    val track: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val border: Color,
    val divider: Color,
    val blue: Color,
    val bluePressed: Color,
    val blueSoft: Color,
    val onBlue: Color,
    /** Content color placed on top of an inverted `text`-colored background (selected chips). */
    val onText: Color,
    val uncheckedTrack: Color,
    val green: Color,
    val greenSoft: Color,
    val red: Color,
    val redSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val codeBg: Color,
    val avatarGradient: List<Color>,
    val avatarBorder: Color,
    val onAvatarDotRing: Color,
    val toolTraceBg: Color,
)

private val LightPalette = KokuaPalette(
    dark = false,
    bg = Color(0xFFFFFFFF),
    surface = Color(0xFFF2F2F3),
    surfaceStrong = Color(0xFFE8E8EA),
    card = Color(0xFFFFFFFF),
    track = Color(0xFFF2F2F3),
    text = Color(0xFF0A0A0B),
    textSecondary = Color(0xFF6E6E73),
    textTertiary = Color(0xFFA1A1A6),
    border = Color(0xFFE5E5EA),
    divider = Color(0xFFE5E5EA),
    blue = Color(0xFF3B82F6),
    bluePressed = Color(0xFF2F6FE0),
    blueSoft = Color(0xFFE8F0FE),
    onBlue = Color(0xFFFFFFFF),
    onText = Color(0xFFFFFFFF),
    uncheckedTrack = Color(0xFFD1D1D6),
    green = Color(0xFF34C759),
    greenSoft = Color(0xFFE4F5EA),
    red = Color(0xFFE5484D),
    redSoft = Color(0xFFFDECEC),
    amber = Color(0xFFB26A00),
    amberSoft = Color(0xFFFFF3DE),
    codeBg = Color(0xFFE9EBF0),
    avatarGradient = listOf(Color(0xFFF3F4F8), Color(0xFFEAF2FF), Color(0xFFF4F0FF)),
    avatarBorder = Color(0xFFFFFFFF),
    onAvatarDotRing = Color(0xFFFFFFFF),
    toolTraceBg = Color(0xB8FFFFFF),
)

private val DarkPalette = KokuaPalette(
    dark = true,
    bg = Color(0xFF000000),
    surface = Color(0xFF1C1C1E),
    surfaceStrong = Color(0xFF2C2C2E),
    card = Color(0xFF1C1C1E),
    track = Color(0xFF1C1C1E),
    text = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF98989F),
    textTertiary = Color(0xFF6C6C70),
    border = Color(0xFF2C2C2E),
    divider = Color(0xFF2C2C2E),
    blue = Color(0xFF3B82F6),
    bluePressed = Color(0xFF2F6FDB),
    blueSoft = Color(0xFF14243F),
    onBlue = Color(0xFFFFFFFF),
    onText = Color(0xFF000000),
    uncheckedTrack = Color(0xFF3A3A3C),
    green = Color(0xFF34C759),
    greenSoft = Color(0xFF122B1B),
    red = Color(0xFFFF453A),
    redSoft = Color(0xFF331714),
    amber = Color(0xFFFFB020),
    amberSoft = Color(0xFF2E2413),
    codeBg = Color(0xFF2C2C2E),
    avatarGradient = listOf(Color(0xFF2A2118), Color(0xFF172236), Color(0xFF231D33)),
    avatarBorder = Color(0xFF2C2C2E),
    onAvatarDotRing = Color(0xFF000000),
    toolTraceBg = Color(0xFF2C2C2E),
)

val LocalKokuaColors = staticCompositionLocalOf { LightPalette }

object KokuaColors {
    val current: KokuaPalette
        @Composable @ReadOnlyComposable get() = LocalKokuaColors.current
}

private val LightColorScheme = lightColorScheme(
    primary = LightPalette.blue,
    onPrimary = Color.White,
    primaryContainer = LightPalette.blueSoft,
    onPrimaryContainer = LightPalette.bluePressed,
    secondary = LightPalette.text,
    onSecondary = Color.White,
    secondaryContainer = LightPalette.surface,
    onSecondaryContainer = LightPalette.text,
    background = LightPalette.bg,
    onBackground = LightPalette.text,
    surface = LightPalette.bg,
    onSurface = LightPalette.text,
    surfaceVariant = LightPalette.surface,
    onSurfaceVariant = LightPalette.textSecondary,
    outline = LightPalette.border,
    outlineVariant = LightPalette.border,
    error = LightPalette.red,
    onError = Color.White,
    errorContainer = LightPalette.redSoft,
    onErrorContainer = LightPalette.red,
    scrim = Color(0x66000000),
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPalette.blue,
    onPrimary = Color.White,
    primaryContainer = DarkPalette.blueSoft,
    onPrimaryContainer = DarkPalette.blue,
    secondary = DarkPalette.text,
    onSecondary = Color(0xFF111214),
    secondaryContainer = DarkPalette.surface,
    onSecondaryContainer = DarkPalette.text,
    background = DarkPalette.bg,
    onBackground = DarkPalette.text,
    surface = DarkPalette.bg,
    onSurface = DarkPalette.text,
    surfaceVariant = DarkPalette.surface,
    onSurfaceVariant = DarkPalette.textSecondary,
    outline = DarkPalette.border,
    outlineVariant = DarkPalette.border,
    error = DarkPalette.red,
    onError = Color.White,
    errorContainer = DarkPalette.redSoft,
    onErrorContainer = DarkPalette.red,
    scrim = Color(0xB3000000),
)

private val KokuaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 36.sp,
        lineHeight = 46.sp, letterSpacing = 0.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 32.sp,
        lineHeight = 42.sp, letterSpacing = 0.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 27.sp,
        lineHeight = 37.sp, letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 23.sp,
        lineHeight = 32.sp, letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Bold, fontSize = 21.sp,
        lineHeight = 29.sp, letterSpacing = 0.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.SemiBold, fontSize = 17.5.sp,
        lineHeight = 25.sp, letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp,
        lineHeight = 22.sp, letterSpacing = 0.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Normal, fontSize = 16.sp,
        lineHeight = 25.sp, letterSpacing = 0.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Normal, fontSize = 15.sp,
        lineHeight = 23.sp, letterSpacing = 0.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Normal, fontSize = 13.5.sp,
        lineHeight = 20.sp, letterSpacing = 0.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp,
        lineHeight = 22.sp, letterSpacing = 0.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Medium, fontSize = 13.5.sp,
        lineHeight = 19.sp, letterSpacing = 0.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = Vazirmatn, fontWeight = FontWeight.Medium, fontSize = 12.sp,
        lineHeight = 16.sp, letterSpacing = 0.sp,
    ),
)

private fun colorSchemeFor(palette: KokuaPalette) = if (palette.dark) {
    darkColorScheme(
        primary = palette.blue,
        onPrimary = palette.onBlue,
        primaryContainer = palette.blueSoft,
        onPrimaryContainer = palette.blue,
        secondary = palette.text,
        onSecondary = Color(0xFF111214),
        secondaryContainer = palette.surface,
        onSecondaryContainer = palette.text,
        background = palette.bg,
        onBackground = palette.text,
        surface = palette.bg,
        onSurface = palette.text,
        surfaceVariant = palette.surface,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.border,
        outlineVariant = palette.border,
        error = palette.red,
        onError = Color.White,
        errorContainer = palette.redSoft,
        onErrorContainer = palette.red,
        scrim = Color(0xB3000000),
    )
} else {
    lightColorScheme(
        primary = palette.blue,
        onPrimary = Color.White,
        primaryContainer = palette.blueSoft,
        onPrimaryContainer = palette.bluePressed,
        secondary = palette.text,
        onSecondary = Color.White,
        secondaryContainer = palette.surface,
        onSecondaryContainer = palette.text,
        background = palette.bg,
        onBackground = palette.text,
        surface = palette.bg,
        onSurface = palette.text,
        surfaceVariant = palette.surface,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.border,
        outlineVariant = palette.border,
        error = palette.red,
        onError = Color.White,
        errorContainer = palette.redSoft,
        onErrorContainer = palette.red,
        scrim = Color(0x66000000),
    )
}

@Composable
fun KokuaTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    CompositionLocalProvider(LocalKokuaColors provides palette) {
        MaterialTheme(
            colorScheme = colorSchemeFor(palette),
            typography = KokuaTypography,
            content = content,
        )
    }
}

/** Convenience accessors so screens read palette colors as [KokuaColors.current]. */
val PaletteBg: Color @Composable @ReadOnlyComposable get() = KokuaColors.current.bg
val PaletteText: Color @Composable @ReadOnlyComposable get() = KokuaColors.current.text
val PaletteSecondary: Color @Composable @ReadOnlyComposable get() = KokuaColors.current.textSecondary
