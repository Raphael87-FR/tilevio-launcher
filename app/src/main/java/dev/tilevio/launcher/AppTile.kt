package dev.tilevio.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

@Composable
fun AppTile(
    app: App,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onOpen: () -> Unit,
    /** Called on a long press with the Tile's bounds in the root, under which its menu opens. */
    onOpenMenu: (anchor: Rect) -> Unit,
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
        Image(
            bitmap = (app.banner ?: app.icon).asImageBitmap(),
            contentDescription = app.label,
            contentScale = if (app.banner == null) ContentScale.Inside else ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(TileGeometry.ASPECT_RATIO)
                .clip(RoundedCornerShape(RemoteTokens.TileCornerRadius))
                .onGloballyPositioned { coordinates -> bounds = coordinates.boundsInRoot() }
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp && event.key == Key.DirectionUp && upFocusRequester != null) {
                        upFocusRequester.requestFocus()
                        true
                    } else {
                        false
                    }
                }
                .remoteInteractive(
                    onActivate = onOpen,
                    focusStyle = { focused -> tileFocusOutline(focused) },
                    focusRequester = focusRequester,
                    onFocusChange = { focused -> if (focused) onFocused() },
                    enabled = enabled,
                    onLongActivate = { onOpenMenu(bounds) },
                ),
        )
        if (lifted) {
            MoveArrow("‹", Modifier.align(Alignment.CenterStart).offset(x = -MoveArrowOffset))
            MoveArrow("›", Modifier.align(Alignment.CenterEnd).offset(x = MoveArrowOffset))
        }
    }
}

@Composable
private fun MoveArrow(text: String, modifier: Modifier) {
    BasicText(
        text = text,
        modifier = modifier.clearAndSetSemantics { },
        style = TextStyle(color = Color.White, fontSize = 32.sp),
    )
}

private const val LIFTED_SCALE = 1.08f

/** Puts each arrow in the gutter beside the Tile. */
private val MoveArrowOffset: Dp = 20.dp
