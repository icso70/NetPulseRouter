package com.netpulse.router.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object NetPulseColors {
    val BgDark = Color(0xFF090D16)
    val SurfaceDark = Color(0xFF111827)
    val SurfaceVariantDark = Color(0xFF192338)
    val BorderDark = Color(0xFF23324D)

    val BgLight = Color(0xFFF3F6FB)
    val SurfaceLight = Color(0xFFFFFFFF)
    val SurfaceVariantLight = Color(0xFFE8EEF8)
    val BorderLight = Color(0xFFD1DCEB)

    val Teal = Color(0xFF00E5C3)
    val TealDark = Color(0xFF009E88)
    val Sky = Color(0xFF38BDF8)
    val Indigo = Color(0xFF818CF8)
    val Amber = Color(0xFFF59E0B)
    val Coral = Color(0xFFFB7185)
    val Emerald = Color(0xFF10B981)
    val TextMutedDark = Color(0xFF94A3B8)
    val TextMutedLight = Color(0xFF64748B)
}

private val DarkPalette = darkColorScheme(
    primary = NetPulseColors.Teal,
    onPrimary = Color(0xFF04221D),
    secondary = NetPulseColors.Sky,
    onSecondary = Color(0xFF062030),
    tertiary = NetPulseColors.Indigo,
    background = NetPulseColors.BgDark,
    onBackground = Color(0xFFF1F5F9),
    surface = NetPulseColors.SurfaceDark,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = NetPulseColors.SurfaceVariantDark,
    onSurfaceVariant = NetPulseColors.TextMutedDark,
    outline = NetPulseColors.BorderDark,
    error = NetPulseColors.Coral
)

private val LightPalette = lightColorScheme(
    primary = NetPulseColors.TealDark,
    onPrimary = Color.White,
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    tertiary = Color(0xFF4F46E5),
    background = NetPulseColors.BgLight,
    onBackground = Color(0xFF0F172A),
    surface = NetPulseColors.SurfaceLight,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = NetPulseColors.SurfaceVariantLight,
    onSurfaceVariant = NetPulseColors.TextMutedLight,
    outline = NetPulseColors.BorderLight,
    error = Color(0xFFE11D48)
)

@Composable
fun NetPulseTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkPalette else LightPalette,
        content = content
    )
}
