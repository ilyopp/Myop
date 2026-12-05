package com.myop.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

private fun tone(hue: Float, saturation: Float, lightness: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f
    return Color(
        ColorUtils.HSLToColor(floatArrayOf(h, saturation.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f))),
    )
}

fun schemeFromSeed(seed: Color): ColorScheme {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(seed.toArgb(), hsl)
    val h = hsl[0]
    val c = if (hsl[1] < 0.12f) hsl[1] else hsl[1].coerceIn(0.40f, 0.85f)

    val primary = tone(h, c, 0.75f)
    val secondary = tone(h, c * 0.45f, 0.75f)
    val tertiary = tone(h + 60f, c * 0.5f, 0.75f)
    val surface = tone(h, c * 0.30f, 0.07f)

    return darkColorScheme(
        primary = primary,
        onPrimary = tone(h, c, 0.15f),
        primaryContainer = tone(h, c * 0.8f, 0.30f),
        onPrimaryContainer = tone(h, c, 0.90f),
        inversePrimary = tone(h, c, 0.40f),
        secondary = secondary,
        onSecondary = tone(h, c * 0.45f, 0.15f),
        secondaryContainer = tone(h, c * 0.35f, 0.30f),
        onSecondaryContainer = tone(h, c * 0.35f, 0.90f),
        tertiary = tertiary,
        onTertiary = tone(h + 60f, c * 0.5f, 0.15f),
        tertiaryContainer = tone(h + 60f, c * 0.4f, 0.30f),
        onTertiaryContainer = tone(h + 60f, c * 0.4f, 0.90f),
        background = surface,
        onBackground = tone(h, c * 0.10f, 0.90f),
        surface = surface,
        onSurface = tone(h, c * 0.10f, 0.90f),
        surfaceVariant = tone(h, c * 0.25f, 0.20f),
        onSurfaceVariant = tone(h, c * 0.15f, 0.80f),
        surfaceTint = primary,
        outline = tone(h, c * 0.15f, 0.60f),
        outlineVariant = tone(h, c * 0.20f, 0.30f),
        surfaceDim = tone(h, c * 0.30f, 0.05f),
        surfaceBright = tone(h, c * 0.25f, 0.24f),
        surfaceContainerLowest = tone(h, c * 0.30f, 0.04f),
        surfaceContainerLow = tone(h, c * 0.30f, 0.09f),
        surfaceContainer = tone(h, c * 0.28f, 0.12f),
        surfaceContainerHigh = tone(h, c * 0.27f, 0.16f),
        surfaceContainerHighest = tone(h, c * 0.26f, 0.20f),
    )
}
