package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.nova.core.database.NovaThemeMode

private val NovaDarkColorScheme = darkColorScheme(
    primary = NovaNeonGreen,
    onPrimary = NovaMatteBlack,
    primaryContainer = NovaDarkGreenContainer,
    onPrimaryContainer = NovaNeonGreen,
    secondary = NovaEmeraldCore,
    onSecondary = NovaMatteBlack,
    secondaryContainer = NovaSurfaceElevated,
    onSecondaryContainer = NovaInkLight,
    tertiary = NovaDeepEmerald,
    onTertiary = NovaMatteBlack,
    background = NovaMatteBlack,
    onBackground = NovaInkLight,
    surface = NovaSurfaceDark,
    onSurface = NovaInkLight,
    surfaceVariant = NovaSurfaceElevated,
    onSurfaceVariant = NovaInkMuted,
    outline = NovaOutlineDark,
    error = NovaErrorCoral,
    onError = NovaMatteBlack
)

private val NovaLightColorScheme = lightColorScheme(
    primary = NovaEmeraldLightPrimary,
    onPrimary = NovaWhite,
    primaryContainer = NovaEmeraldLightContainer,
    onPrimaryContainer = Color(0xFF064E3B),
    secondary = Color(0xFF047857),
    onSecondary = NovaWhite,
    secondaryContainer = NovaSurfaceSoft,
    onSecondaryContainer = NovaInkPrimary,
    tertiary = Color(0xFF10B981),
    onTertiary = NovaWhite,
    background = NovaCanvasLight,
    onBackground = NovaInkPrimary,
    surface = NovaWhite,
    onSurface = NovaInkPrimary,
    surfaceVariant = NovaSurfaceSoft,
    onSurfaceVariant = NovaInkSecondary,
    outline = NovaOutlineSubtle,
    error = Color(0xFFDC2626),
    onError = NovaWhite
)

private val NovaShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun NovaTheme(
    themeMode: NovaThemeMode = NovaThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        NovaThemeMode.DARK -> true
        NovaThemeMode.LIGHT -> false
        NovaThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colors = if (useDark) NovaDarkColorScheme else NovaLightColorScheme

    MaterialTheme(
        colorScheme = colors,
        typography = Typography,
        shapes = NovaShapes,
        content = content
    )
}
