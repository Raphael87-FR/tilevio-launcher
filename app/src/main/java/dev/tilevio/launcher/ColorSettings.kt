package dev.tilevio.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The sliders that adjust [savedColor], as a draft that [onPreview] shows live and that only [onSave]
 * stores. Whoever leaves this level ends the preview.
 */
@Composable
internal fun ColumnScope.ColorSettings(
    savedColor: WallpaperSelection.Solid,
    onPreview: (WallpaperSelection.Solid) -> Unit,
    onSave: (WallpaperSelection.Solid) -> Unit,
) {
    var draft by remember { mutableStateOf(savedColor) }
    val hueFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        requestFocusNextFrame { hueFocusRequester }
    }
    // Runs once the Wallpaper level, just left, has ended its own preview, and before the next frame.
    DisposableEffect(Unit) {
        onPreview(draft)
        onDispose { }
    }
    fun adjust(color: WallpaperSelection.Solid) {
        draft = color
        onPreview(color)
    }
    SettingsList(modifier = Modifier.weight(1f)) {
        ColorComponent.entries.forEach { component ->
            ColorSlider(
                component = component,
                color = draft,
                // Several keys can arrive before the next composition: each one starts from the latest draft.
                onStep = { step -> adjust(component.set(draft, component.get(draft) + step)) },
                onSet = { value -> adjust(component.set(draft, value)) },
                onSave = { onSave(draft) },
                focusRequester = hueFocusRequester.takeIf { component == ColorComponent.Hue },
            )
        }
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WallpaperPreview(
                draft,
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.size(width = 48.dp, height = 27.dp),
            )
            RowLabel(draft.hexCode)
        }
    }
    SettingsHint(stringResource(R.string.wallpaper_color_hint))
}

/** What a slider changes in a color, from 0 to [max]. */
private enum class ColorComponent(val labelRes: Int, val valueRes: Int, val max: Int) {
    Hue(R.string.wallpaper_hue, R.string.degrees, max = 359),
    Saturation(R.string.wallpaper_saturation, R.string.percent, max = 100),
    Lightness(R.string.wallpaper_lightness, R.string.percent, max = 100);

    fun get(color: WallpaperSelection.Solid): Int = when (this) {
        Hue -> color.hue
        Saturation -> color.saturation
        Lightness -> color.lightness
    }

    /** [color] with this component at [value], or at the nearest end of its range. */
    fun set(color: WallpaperSelection.Solid, value: Int): WallpaperSelection.Solid {
        val bounded = value.coerceIn(0, max)
        return when (this) {
            Hue -> color.copy(hue = bounded)
            Saturation -> color.copy(saturation = bounded)
            Lightness -> color.copy(lightness = bounded)
        }
    }

    /**
     * The colors this component leads to from [color], evenly spaced. Between two of them the change is linear.
     * Hue shows vivid colors, so that its track says something even for a grey.
     */
    fun track(color: WallpaperSelection.Solid): List<Color> = when (this) {
        Hue -> vividHues
        Saturation -> listOf(0, 100).map { saturation -> color.copy(saturation = saturation).color }
        Lightness -> listOf(0, 50, 100).map { lightness -> color.copy(lightness = lightness).color }
    }
}

private val vividHues: List<Color> =
    (0..359).map { hue -> WallpaperSelection.Solid(hue, saturation = 100, lightness = 50).color }

/**
 * How many repeats of a held key make the step grow by one. Android repeats a key about every 50 ms, so that
 * holding it crosses the whole hue range in about four seconds.
 */
private const val REPEATS_PER_STEP_GROWTH = 8

/**
 * A Settings row whose value Left and Right change by one, then faster and faster while they are held; it keeps
 * them at both ends too. OK saves the color.
 */
@Composable
private fun ColorSlider(
    component: ColorComponent,
    color: WallpaperSelection.Solid,
    onStep: (step: Int) -> Unit,
    onSet: (value: Int) -> Unit,
    onSave: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val value = component.get(color)
    val valueText = stringResource(component.valueRes, value)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) {
                    onStep(direction * (1 + event.nativeKeyEvent.repeatCount / REPEATS_PER_STEP_GROWTH))
                }
                true
            }
            .semantics {
                progressBarRangeInfo =
                    ProgressBarRangeInfo(value.toFloat(), 0f..component.max.toFloat(), steps = component.max - 1)
                // Otherwise Android announces the share of the range, a wrong value for a hue.
                stateDescription = valueText
                setProgress { target ->
                    onSet(target.roundToInt())
                    true
                }
            }
            .remoteInteractive(
                onActivate = onSave,
                focusStyle = { focused -> settingsRowFocus(focused) },
                focusRequester = focusRequester,
                mergeDescendants = true,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowLabel(stringResource(component.labelRes))
            RowValue(valueText)
        }
        SliderTrack(fraction = value.toFloat() / component.max, colors = component.track(color))
    }
}

/** A gradient of [colors] with a thumb at [fraction] of its width, centered on the color it stands for. */
@Composable
private fun SliderTrack(fraction: Float, colors: List<Color>) {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp)
            .drawBehind {
                val radius = size.height / 2
                val trackHeight = 8.dp.toPx()
                val trackTop = Offset(0f, (size.height - trackHeight) / 2)
                val trackSize = Size(size.width, trackHeight)
                val corner = CornerRadius(trackHeight / 2)
                drawRoundRect(
                    brush = Brush.horizontalGradient(colors, startX = radius, endX = size.width - radius),
                    topLeft = trackTop,
                    size = trackSize,
                    cornerRadius = corner,
                )
                // Tells a dark track from the panel, as for the swatches.
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.3f),
                    topLeft = trackTop,
                    size = trackSize,
                    cornerRadius = corner,
                    style = Stroke(width = 1.dp.toPx()),
                )
                val thumb = Offset(radius + (size.width - 2 * radius) * fraction, size.height / 2)
                // The dark edge keeps the white thumb visible on a light track.
                drawCircle(RemoteTokens.ForegroundDark, radius = radius, center = thumb)
                drawCircle(RemoteTokens.ForegroundLight, radius = radius - 2.dp.toPx(), center = thumb)
            },
    )
}
