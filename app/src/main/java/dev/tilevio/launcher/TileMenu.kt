package dev.tilevio.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * The menu of a Tile, placed under [anchor] (the Tile's bounds in the root) and kept on screen.
 * It takes the focus when it opens; the caller keeps every other element unfocusable meanwhile.
 */
@Composable
internal fun TileMenu(
    anchor: Rect,
    surface: Color,
    onMove: () -> Unit,
    onHide: () -> Unit,
) {
    val moveFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        moveFocusRequester.requestFocus()
    }
    Column(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val gap = TileMenuGap.roundToPx()
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        x = anchor.left.roundToInt().coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0)),
                        y = (anchor.bottom.roundToInt() + gap)
                            .coerceAtMost((constraints.maxHeight - placeable.height).coerceAtLeast(0)),
                    )
                }
            }
            .width(240.dp)
            .background(surface, RoundedCornerShape(RemoteTokens.SettingsRowCornerRadius))
            .padding(8.dp),
    ) {
        TileMenuRow(R.string.tile_menu_move, onClick = onMove, focusRequester = moveFocusRequester)
        TileMenuRow(R.string.tile_menu_hide, onClick = onHide)
    }
}

private val TileMenuGap = 8.dp

@Composable
private fun TileMenuRow(labelRes: Int, onClick: () -> Unit, focusRequester: FocusRequester? = null) {
    BasicText(
        text = stringResource(labelRes),
        modifier = Modifier
            .remoteInteractive(
                onActivate = onClick,
                focusStyle = { focused -> settingsRowFocus(focused) },
                focusRequester = focusRequester,
            )
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        style = TextStyle(color = Color.White, fontSize = 20.sp),
    )
}
