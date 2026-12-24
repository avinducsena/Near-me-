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

private val NearbyCityLightColorScheme = lightColorScheme(
    primary = Navy900,
    onPrimary = PureWhite,
    primaryContainer = Azure100,
    onPrimaryContainer = Navy900,
    secondary = Azure600,
    onSecondary = PureWhite,
    secondaryContainer = MistSurfaceVariant,
    onSecondaryContainer = InkPrimary,
    tertiary = SignalEmerald600,
    onTertiary = PureWhite,
    tertiaryContainer = SignalEmerald100,
    onTertiaryContainer = SignalEmerald900,
    background = MistBackground,
    onBackground = InkPrimary,
    surface = PureWhite,
    onSurface = InkPrimary,
    surfaceVariant = MistSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    outline = MistOutline,
    outlineVariant = MistOutlineSubtle,
    error = SignalCoral600,
    onError = PureWhite,
    errorContainer = SignalCoral100,
    onErrorContainer = SignalCoral900
)

private val NearbyCityDarkColorScheme = darkColorScheme(
    primary = Azure300,
    onPrimary = Navy950,
    primaryContainer = Navy700,
    onPrimaryContainer = NightTextPrimary,
    secondary = Azure500,
    onSecondary = Navy950,
    secondaryContainer = Navy700,
    onSecondaryContainer = NightTextPrimary,
    tertiary = SignalEmerald400,
    onTertiary = Navy950,
    tertiaryContainer = SignalEmerald900,
    onTertiaryContainer = SignalEmerald100,
    background = Navy950,
    onBackground = NightTextPrimary,
    surface = Navy800,
    onSurface = NightTextPrimary,
    surfaceVariant = Navy700,
    onSurfaceVariant = NightTextSecondary,
    outline = NightOutline,
    outlineVariant = NightOutlineSubtle,
    error = SignalCoral400,
    onError = Color(0xFF2C0606),
    errorContainer = SignalCoral900,
    onErrorContainer = SignalCoral100
)

private val NearbyCityShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NearbyCityTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) NearbyCityDarkColorScheme else NearbyCityLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = NearbyCityShapes,
        content = content
    )
}
