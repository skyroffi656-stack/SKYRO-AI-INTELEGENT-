package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val SkyroDarkColorScheme = darkColorScheme(
    primary = SkyroBlue,
    onPrimary = Color.White,
    primaryContainer = SkyroBlueContainer,
    onPrimaryContainer = SkyroBlueBright,
    secondary = SkyroPurple,
    onSecondary = Color.White,
    secondaryContainer = SkyroPurpleContainer,
    onSecondaryContainer = SkyroPurpleSoft,
    tertiary = SkyroCyan,
    onTertiary = MidnightBg,
    background = MidnightBg,
    onBackground = TextPrimary,
    surface = MidnightSurface,
    onSurface = TextPrimary,
    surfaceVariant = MidnightElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = MidnightBg,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightElevated,
    surfaceContainerHigh = MidnightCard,
    surfaceContainerHighest = Color(0xFF202C4D),
    outline = MidnightBorder,
    outlineVariant = MidnightBorderSubtle,
    error = StatusError,
    onError = MidnightBg,
    errorContainer = StatusErrorContainer,
    onErrorContainer = StatusError
)

private val SkyroShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SkyroTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SkyroDarkColorScheme,
        typography = SkyroTypography,
        shapes = SkyroShapes,
        content = content
    )
}
