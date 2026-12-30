package dev.tilevio.launcher

import android.view.ViewConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Design-system tokens from `.interface-design/system.md`. */
internal object RemoteTokens {
    /** The two colors of what is drawn directly on the Wallpaper: see [wallpaperForeground]. */
    val ForegroundLight = Color.White
    val ForegroundDark = Color(0xFF171717)

    val TileCornerRadius = 12.dp
    val TileFocusOutlineWidth = 4.dp
    val TileFocusContrastWidth = 2.dp

    val ControlBorderFocusedWidth = 3.dp
    val ControlCornerRadius = 8.dp

    /** The share of white mixed into the Wallpaper color for the Settings panel surface. */
    const val SettingsPanelWhiteMix = 0.08f
    val SettingsScrim = Color.Black.copy(alpha = 0.32f)
    val SettingsRowFocused = Color.White.copy(alpha = 0.16f)
    val SettingsRowCornerRadius = 12.dp
    val SettingsSecondaryText = Color.White.copy(alpha = 0.66f)
    val SettingsDivider = Color.White.copy(alpha = 0.14f)
}

internal val activationKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)

/**
 * While [enabled], makes an element focusable, activates it on KeyUp of an activation key
 * pressed on it, and exposes an accessible click action. With [onLongActivate], holding the key
 * for the system long-press duration calls it instead, once the key repeats. [focusStyle] is
 * applied before focus handling, so it can draw around or behind the element's content.
 */
internal fun Modifier.remoteInteractive(
    onActivate: () -> Unit,
    focusStyle: Modifier.(focused: Boolean) -> Modifier,
    focusRequester: FocusRequester? = null,
    onFocusChange: (focused: Boolean) -> Unit = {},
    selected: Boolean? = null,
    mergeDescendants: Boolean = false,
    enabled: Boolean = true,
    onLongActivate: (() -> Unit)? = null,
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    // A key released here after being pressed elsewhere, such as on the Tile whose long press opened a menu, activates nothing.
    var pressed by remember { mutableStateOf(false) }
    this
        .focusStyle(focused)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .focusProperties { if (!enabled) canFocus = false }
        .onFocusChanged { state ->
            focused = state.isFocused
            if (!state.isFocused) pressed = false
            onFocusChange(state.isFocused)
        }
        .onKeyEvent { event ->
            if (!enabled || event.key !in activationKeys) return@onKeyEvent false
            val nativeEvent = event.nativeKeyEvent
            when {
                event.type == KeyEventType.KeyDown && nativeEvent.repeatCount == 0 -> {
                    pressed = true
                    false
                }
                event.type == KeyEventType.KeyDown && pressed && onLongActivate != null &&
                    nativeEvent.eventTime - nativeEvent.downTime >= ViewConfiguration.getLongPressTimeout() -> {
                    pressed = false
                    onLongActivate()
                    true
                }
                event.type == KeyEventType.KeyUp && pressed -> {
                    pressed = false
                    onActivate()
                    true
                }
                else -> false
            }
        }
        .focusable()
        .semantics(mergeDescendants = mergeDescendants) {
            if (selected != null) this.selected = selected
            if (enabled) {
                onClick {
                    onActivate()
                    true
                }
                if (onLongActivate != null) {
                    onLongClick {
                        onLongActivate()
                        true
                    }
                }
            } else {
                disabled()
            }
        }
}

/** Focuses the element of [focusRequester], if any, once the current composition is on screen and can take the focus. */
internal suspend fun requestFocusNextFrame(focusRequester: () -> FocusRequester?) {
    withFrameNanos { }
    focusRequester()?.requestFocus()
}

/** Outline in the Wallpaper [foreground] with an inner edge in the opposite color, drawn over the content. */
internal fun Modifier.tileFocusOutline(focused: Boolean, foreground: Color): Modifier = drawWithContent {
    drawContent()
    if (focused) {
        val cornerRadius = RemoteTokens.TileCornerRadius.toPx()
        val focusWidth = RemoteTokens.TileFocusOutlineWidth.toPx()
        val contrastWidth = RemoteTokens.TileFocusContrastWidth.toPx()
        val contrastInset = focusWidth + contrastWidth / 2
        drawRoundRect(
            color = foreground,
            topLeft = Offset(focusWidth / 2, focusWidth / 2),
            size = Size(size.width - focusWidth, size.height - focusWidth),
            cornerRadius = CornerRadius(cornerRadius - focusWidth / 2),
            style = Stroke(width = focusWidth),
        )
        drawRoundRect(
            color = oppositeForeground(foreground),
            topLeft = Offset(contrastInset, contrastInset),
            size = Size(
                size.width - 2 * contrastInset,
                size.height - 2 * contrastInset,
            ),
            cornerRadius = CornerRadius(cornerRadius - contrastInset),
            style = Stroke(width = contrastWidth),
        )
    }
}

/** Settings gear frame: an outline in the Wallpaper [foreground] while [highlighted], nothing at rest. */
internal fun Modifier.controlFrame(highlighted: Boolean, foreground: Color): Modifier =
    if (highlighted) {
        border(
            width = RemoteTokens.ControlBorderFocusedWidth,
            color = foreground,
            shape = RoundedCornerShape(RemoteTokens.ControlCornerRadius),
        )
    } else {
        this
    }

/** Settings row focus: a translucent white fill, with no resting container or border. */
internal fun Modifier.settingsRowFocus(focused: Boolean): Modifier =
    if (focused) {
        background(RemoteTokens.SettingsRowFocused, RoundedCornerShape(RemoteTokens.SettingsRowCornerRadius))
    } else {
        this
    }
