package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val ScopeCraftDarkScheme = darkColorScheme(
    primary = SafetyAmber,
    onPrimary = Color(0xFF140C00),
    primaryContainer = SafetyAmberContainerDark,
    onPrimaryContainer = OnSafetyAmberContainerDark,
    secondary = LaserCyan,
    onSecondary = Color(0xFF001E24),
    secondaryContainer = LaserCyanContainerDark,
    onSecondaryContainer = OnLaserCyanContainerDark,
    tertiary = TradeEmerald,
    onTertiary = Color(0xFF002116),
    tertiaryContainer = TradeEmeraldContainerDark,
    onTertiaryContainer = OnTradeEmeraldContainerDark,
    background = BlueprintCharcoal,
    onBackground = TextPrimaryDark,
    surface = BlueprintSlate,
    onSurface = TextPrimaryDark,
    surfaceVariant = BlueprintCard,
    onSurfaceVariant = TextSecondaryDark,
    outline = BlueprintBorder,
    error = AlertCrimson,
    onError = Color.White
)

private val ScopeCraftLightScheme = lightColorScheme(
    primary = SafetyAmberDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5C4),
    onPrimaryContainer = Color(0xFF2B1500),
    secondary = LaserCyanDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD6F7FF),
    onSecondaryContainer = Color(0xFF00242B),
    tertiary = TradeEmeraldDark,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF022C22),
    background = DaylightBackground,
    onBackground = TextPrimaryLight,
    surface = DaylightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = DaylightCard,
    onSurfaceVariant = TextSecondaryLight,
    outline = DaylightBorder,
    error = AlertCrimson,
    onError = Color.White
)

val ScopeCraftShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun ScopeCraftTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ScopeCraftDarkScheme else ScopeCraftLightScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = ScopeCraftShapes,
        content = content
    )
}
