package dev.tilevio.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

@Composable
internal fun LauncherTile(
    tile: Tile,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onOpen: () -> Unit,
    /** Called on a long press with the Tile's bounds in the root, under which its menu opens. */
    onOpenMenu: (anchor: Rect) -> Unit,
    /** The color of the focus outline and the move arrows, legible on the Wallpaper. */
    foreground: Color,
    upFocusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    /** While the remote moves the Tile: slightly scaled above its neighbours, with arrows on both sides. */
    lifted: Boolean = false,
) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        modifier = Modifier
            .zIndex(if (lifted) 1f else 0f)
            .graphicsLayer {
                val scale = if (lifted) LIFTED_SCALE else 1f
                scaleX = scale
                scaleY = scale
            },
        contentAlignment = Alignment.Center,
    ) {
        val tileModifier = Modifier
            .fillMaxWidth()
            .aspectRatio(TileGeometry.ASPECT_RATIO)
            .clip(RoundedCornerShape(RemoteTokens.TileCornerRadius))
            .onGloballyPositioned { coordinates -> bounds = coordinates.boundsInRoot() }
            .focusProperties { if (upFocusRequester != null) up = upFocusRequester }
            .remoteInteractive(
                onActivate = onOpen,
                focusStyle = { focused -> tileFocusOutline(focused, foreground) },
                focusRequester = focusRequester,
                onFocusChange = { focused -> if (focused) onFocused() },
                mergeDescendants = true,
                enabled = enabled,
                onLongActivate = { onOpenMenu(bounds) },
            )
        when (tile) {
            is App -> AppArtwork(tile, tileModifier)
            is Input -> InputNameplate(tile, foreground, tileModifier)
        }
        if (lifted) {
            MoveArrow("‹", foreground, Modifier.align(Alignment.CenterStart).offset(x = -MoveArrowOffset))
            MoveArrow("›", foreground, Modifier.align(Alignment.CenterEnd).offset(x = MoveArrowOffset))
        }
    }
}

/** The App's banner, or else its icon centered on transparent space. */
@Composable
private fun AppArtwork(app: App, modifier: Modifier) {
    Image(
        bitmap = (app.banner ?: app.icon).asImageBitmap(),
        contentDescription = app.label,
        contentScale = if (app.banner == null) ContentScale.Inside else ContentScale.Fit,
        modifier = modifier,
    )
}

/** An HDMI symbol above the Input's name, which is also what accessibility services announce. */
@Composable
private fun InputNameplate(input: Input, foreground: Color, modifier: Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_hdmi),
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            colorFilter = ColorFilter.tint(foreground),
        )
        BasicText(
            text = input.label,
            style = TextStyle(color = foreground, fontSize = 16.sp, textAlign = TextAlign.Center),
            overflow = TextOverflow.Ellipsis,
            maxLines = 2,
        )
    }
}

@Composable
private fun MoveArrow(text: String, color: Color, modifier: Modifier) {
    BasicText(
        text = text,
        modifier = modifier.clearAndSetSemantics { },
        style = TextStyle(color = color, fontSize = 32.sp),
    )
}

private const val LIFTED_SCALE = 1.08f

/** Puts each arrow in the gutter beside the Tile. */
private val MoveArrowOffset: Dp = 20.dp
