package dev.tilevio.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * The Tile Menu, placed under [anchor] (the Tile’s bounds in the root), or above it when there is no room under it.
 * It takes the focus when it opens; the caller keeps every other element unfocusable meanwhile.
 */
@Composable
internal fun TileMenu(
    anchor: Rect,
    surface: Color,
    onMove: () -> Unit,
    onHide: () -> Unit,
    /** Null for an Input, which has no Info row. */
    onInfo: (() -> Unit)?,
) {
    val moveFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        requestFocusNextFrame { moveFocusRequester }
    }
    Column(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val gap = TileMenuGap.roundToPx()
                val below = anchor.bottom.roundToInt() + gap
                // Above the Tile when it is too low on screen for the menu to fit under it.
                val y = if (below + placeable.height <= constraints.maxHeight) {
                    below
                } else {
                    anchor.top.roundToInt() - gap - placeable.height
                }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        x = anchor.left.roundToInt().coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0)),
                        y = y.coerceAtLeast(0),
                    )
                }
            }
            .width(240.dp)
            .background(surface, RoundedCornerShape(RemoteTokens.SettingsRowCornerRadius))
            .padding(8.dp),
    ) {
        SettingsRow(onClick = onMove, focusRequester = moveFocusRequester) {
            RowLabel(stringResource(R.string.tile_menu_move))
        }
        SettingsRow(onClick = onHide, focusRequester = null) {
            RowLabel(stringResource(R.string.tile_menu_hide))
        }
        if (onInfo != null) {
            SettingsRow(onClick = onInfo, focusRequester = null) {
                RowLabel(stringResource(R.string.tile_menu_info))
            }
        }
    }
}

private val TileMenuGap = 8.dp
