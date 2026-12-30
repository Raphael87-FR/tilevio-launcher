package dev.tilevio.launcher

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils

/** The color this Wallpaper counts as when something must stay legible on it: the default one until it is known. */
private val WallpaperSelection?.legibilityColor: Color
    get() = this?.color ?: WallpaperSelection.Solid.Default.color

/** What Tilevio draws directly on [wallpaper]: white or anthracite, whichever has the higher contrast with it. */
internal fun wallpaperForeground(wallpaper: WallpaperSelection?): Color =
    listOf(RemoteTokens.ForegroundLight, RemoteTokens.ForegroundDark)
        .maxBy { foreground -> contrast(foreground, wallpaper.legibilityColor) }

/** The other of the two foregrounds that [wallpaperForeground] chooses from. */
internal fun oppositeForeground(foreground: Color): Color =
    if (foreground == RemoteTokens.ForegroundLight) RemoteTokens.ForegroundDark else RemoteTokens.ForegroundLight

/**
 * The surface of the Settings panel and of the Tile Menu: the color of [wallpaper] mixed with a little white.
 * When their text would not be legible on it, the lightness of that color is lowered, keeping its hue and saturation.
 */
internal fun panelSurface(wallpaper: WallpaperSelection?): Color {
    val color = wallpaper.legibilityColor
    val surface = panelTint(color)
    if (isPanelTextLegibleOn(surface)) return surface
    val hsl = FloatArray(3).also { ColorUtils.colorToHSL(color.toArgb(), it) }
    return generateSequence(hsl[2] - LIGHTNESS_STEP) { lightness -> lightness - LIGHTNESS_STEP }
        .map { lightness -> panelTint(Color.hsl(hsl[0], hsl[1], lightness.coerceAtLeast(0f))) }
        .first(::isPanelTextLegibleOn)
}

private fun panelTint(color: Color): Color =
    Color.White.copy(alpha = RemoteTokens.SettingsPanelWhiteMix).compositeOver(color)

/** Whether white and secondary text are legible on [surface] and on a focused row over it. */
private fun isPanelTextLegibleOn(surface: Color): Boolean =
    listOf(surface, RemoteTokens.SettingsRowFocused.compositeOver(surface)).all { background ->
        contrast(Color.White, background) >= MIN_TEXT_CONTRAST &&
            contrast(RemoteTokens.SettingsSecondaryText, background) >= MIN_SECONDARY_TEXT_CONTRAST
    }

/** The WCAG contrast ratio of [foreground], which may be translucent, on the opaque [background]. */
private fun contrast(foreground: Color, background: Color): Double =
    ColorUtils.calculateContrast(foreground.toArgb(), background.toArgb())

private const val MIN_TEXT_CONTRAST = 4.5
private const val MIN_SECONDARY_TEXT_CONTRAST = 3.0
private const val LIGHTNESS_STEP = 0.01f
