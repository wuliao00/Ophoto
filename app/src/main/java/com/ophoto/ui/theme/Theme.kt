package com.ophoto.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val OpticalDarkColorScheme = darkColorScheme(
    primary = BrassGold,
    onPrimary = ObsidianBg,
    primaryContainer = ControlPillBg,
    onPrimaryContainer = BrassGold,
    secondary = ShutterOrange,
    onSecondary = TextPrimary,
    tertiary = OpticalEmerald,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ViewfinderSurface,
    onSurface = TextPrimary,
    surfaceVariant = InstrumentDeck,
    onSurfaceVariant = TextSecondary,
    outline = HairlineBorder,
    error = AlertCrimson,
)

@Composable
fun OphotoTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = OpticalDarkColorScheme,
        typography = OphotoTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(32.dp),
        ),
        content = content,
    )
}
