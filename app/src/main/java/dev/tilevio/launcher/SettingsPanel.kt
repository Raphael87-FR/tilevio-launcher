package dev.tilevio.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The Settings panel at [level]. The row of the deeper level just left, [returnedFrom], takes the focus. */
@Composable
internal fun SettingsPanel(
    state: LauncherState,
    wallpaper: WallpaperState,
    level: SettingsLevel,
    returnedFrom: SettingsLevel?,
    onPickWallpaperImage: () -> Unit,
    onOpenTvSettings: () -> Unit,
    isDefaultHome: Boolean,
    onActivateDefaultHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surface = panelSurface(wallpaper.displayed)
    Column(
        modifier = modifier
            .fillMaxWidth(1f / 3)
            .fillMaxHeight()
            .background(surface)
            .padding(top = 28.dp),
    ) {
        level.parent?.let { parent ->
            BasicText(
                text = stringResource(parent.titleRes),
                modifier = Modifier.padding(horizontal = 32.dp),
                style = TextStyle(color = RemoteTokens.SettingsSecondaryText, fontSize = 14.sp),
            )
        }
        BasicText(
            text = stringResource(level.titleRes),
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, bottom = 8.dp),
            style = TextStyle(color = Color.White, fontSize = 28.sp),
        )
        when (level) {
            SettingsLevel.Main -> MainSettings(
                state = state,
                wallpaper = wallpaper,
                returnedFrom = returnedFrom,
                onOpenTvSettings = onOpenTvSettings,
                isDefaultHome = isDefaultHome,
                onActivateDefaultHome = onActivateDefaultHome,
            )
            SettingsLevel.Wallpaper -> WallpaperSettings(
                wallpaper = wallpaper,
                returnedFrom = returnedFrom,
                onOpenColor = { state.openSettingsLevel(SettingsLevel.Color) },
                onPickWallpaperImage = onPickWallpaperImage,
            )
            SettingsLevel.Color -> ColorSettings(
                savedColor = wallpaper.savedColor,
                // Until the next frame, the sliders still get the keys pressed after Back or Home: ignore them.
                onPreview = { color -> if (state.isAdjustingColor) wallpaper.preview(color) },
                onSave = { color ->
                    if (state.isAdjustingColor) {
                        wallpaper.select(color)
                        state.back()
                    }
                },
            )
            SettingsLevel.Apps -> AppsSettings(state, surface)
        }
    }
}

@Composable
private fun ColumnScope.MainSettings(
    state: LauncherState,
    wallpaper: WallpaperState,
    returnedFrom: SettingsLevel?,
    onOpenTvSettings: () -> Unit,
    isDefaultHome: Boolean,
    onActivateDefaultHome: () -> Unit,
) {
    val wallpaperFocusRequester = remember { FocusRequester() }
    val appsFocusRequester = remember { FocusRequester() }
    val activationFocusRequester = remember { FocusRequester() }
    LaunchedEffect(isDefaultHome, returnedFrom) {
        val focusRequester = when {
            returnedFrom == SettingsLevel.Wallpaper -> wallpaperFocusRequester
            returnedFrom == SettingsLevel.Apps -> appsFocusRequester
            !isDefaultHome -> activationFocusRequester
            else -> wallpaperFocusRequester
        }
        requestFocusNextFrame { focusRequester }
    }
    SettingsList(modifier = Modifier.weight(1f)) {
        SettingsRow(
            onClick = { state.openSettingsLevel(SettingsLevel.Wallpaper) },
            focusRequester = wallpaperFocusRequester,
        ) {
            SettingsSummary(stringResource(R.string.wallpaper)) {
                wallpaper.selected?.let { selection ->
                    WallpaperPreview(selection, shape = CircleShape, modifier = Modifier.size(14.dp))
                    RowValue(
                        when (selection) {
                            is WallpaperSelection.Solid -> selection.hexCode
                            is WallpaperSelection.Image -> stringResource(R.string.wallpaper_custom_image)
                        },
                    )
                }
            }
            Chevron()
        }
        SettingsRow(
            onClick = { state.openSettingsLevel(SettingsLevel.Apps) },
            focusRequester = appsFocusRequester,
        ) {
            SettingsSummary(stringResource(R.string.apps)) {
                val hiddenCount = state.hiddenTiles.size
                RowValue(
                    if (hiddenCount == 0) {
                        stringResource(R.string.all_apps_visible)
                    } else {
                        pluralStringResource(R.plurals.hidden_tile_count, hiddenCount, hiddenCount)
                    },
                )
            }
            Chevron()
        }
        SettingsRow(onClick = onOpenTvSettings, focusRequester = null) {
            RowLabel(stringResource(R.string.tv_settings))
            SettingsMark()
        }
        if (!isDefaultHome) {
            SettingsRow(
                onClick = onActivateDefaultHome,
                focusRequester = activationFocusRequester,
            ) {
                RowLabel(stringResource(R.string.set_default_home))
                Chevron()
            }
        }
    }
    BasicText(
        text = stringResource(R.string.version, BuildConfig.VERSION_NAME),
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
        style = TextStyle(color = Color.White.copy(alpha = 0.5f), fontSize = 14.sp),
    )
}

/**
 * The Wallpaper choices. Focusing one previews it behind the Tiles, OK selects the image or opens
 * the sliders of the color, and leaving the level shows the selected Wallpaper again.
 */
@Composable
private fun ColumnScope.WallpaperSettings(
    wallpaper: WallpaperState,
    returnedFrom: SettingsLevel?,
    onOpenColor: () -> Unit,
    onPickWallpaperImage: () -> Unit,
) {
    DisposableEffect(wallpaper) {
        wallpaper.loadImportedImage()
        onDispose { wallpaper.preview(null) }
    }
    val image = wallpaper.importedImage
    val selection = wallpaper.selected
    // Taken again once a stored image is known, which is no new selection.
    val initialSelection = remember(selection == null) { selection }
    val focusedOption: WallpaperSelection? = when {
        // Back from the sliders, "Color" has the focus even over a selected image, until another one is imported.
        returnedFrom == SettingsLevel.Color && selection == initialSelection -> wallpaper.savedColor
        // Until a stored image is known, nothing is selected: the import action takes the focus.
        else -> selection?.takeIf { it !is WallpaperSelection.Image || image != null }
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusedOption) {
        requestFocusNextFrame { focusRequester }
    }
    SettingsList(modifier = Modifier.weight(1f)) {
        val options = listOfNotNull(wallpaper.savedColor, image)
        options.forEach { option ->
            val isSelected = option == selection
            SettingsRow(
                onClick = {
                    when (option) {
                        is WallpaperSelection.Solid -> onOpenColor()
                        is WallpaperSelection.Image -> wallpaper.select(option.choice)
                    }
                },
                focusRequester = focusRequester.takeIf { option == focusedOption },
                onFocusChange = { focused -> if (focused) wallpaper.preview(option.choice) },
                selected = isSelected,
            ) {
                WallpaperPreview(
                    option,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.size(width = 48.dp, height = 27.dp),
                )
                when (option) {
                    is WallpaperSelection.Solid -> {
                        RowLabel(stringResource(R.string.wallpaper_color))
                        RowValue(option.hexCode)
                    }
                    is WallpaperSelection.Image -> RowLabel(stringResource(R.string.wallpaper_custom_image))
                }
                RadioMark(isSelected)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .height(1.dp)
                .background(RemoteTokens.SettingsDivider),
        )
        SettingsRow(
            onClick = onPickWallpaperImage,
            focusRequester = focusRequester.takeIf { focusedOption == null },
            onFocusChange = { focused -> if (focused) wallpaper.preview(null) },
        ) {
            Image(
                painter = painterResource(R.drawable.ic_photo),
                contentDescription = null,
                modifier = Modifier.size(24.dp).alpha(0.66f),
            )
            RowLabel(
                stringResource(if (image == null) R.string.import_wallpaper_image else R.string.change_wallpaper_image),
            )
        }
    }
    SettingsHint(stringResource(R.string.wallpaper_preview_hint))
}

/** What the remote does, at the bottom of a level. */
@Composable
internal fun SettingsHint(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
        style = TextStyle(color = RemoteTokens.SettingsSecondaryText, fontSize = 14.sp),
    )
}

@Composable
internal fun SettingsList(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

/** A full-width Settings row: no resting container, a translucent fill under the remote focus. */
@Composable
internal fun SettingsRow(
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
    onFocusChange: (focused: Boolean) -> Unit = {},
    selected: Boolean? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .remoteInteractive(
                onActivate = onClick,
                focusStyle = { focused -> settingsRowFocus(focused) },
                focusRequester = focusRequester,
                onFocusChange = onFocusChange,
                selected = selected,
                mergeDescendants = true,
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun RowScope.SettingsSummary(label: String, summary: @Composable () -> Unit) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SettingsLabel(label)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { summary() }
    }
}

@Composable
internal fun RowScope.RowLabel(text: String) {
    SettingsLabel(text, Modifier.weight(1f))
}

@Composable
private fun SettingsLabel(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(color = Color.White, fontSize = 18.sp),
    )
}

@Composable
internal fun RowValue(text: String) {
    BasicText(
        text = text,
        style = TextStyle(color = RemoteTokens.SettingsSecondaryText, fontSize = 16.sp),
    )
}

@Composable
private fun Chevron() {
    Image(
        painter = painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        modifier = Modifier.size(20.dp).alpha(0.6f),
    )
}

@Composable
private fun SettingsMark() {
    Image(
        painter = painterResource(R.drawable.ic_settings),
        contentDescription = null,
        modifier = Modifier.size(20.dp).alpha(0.6f),
    )
}

@Composable
private fun RadioMark(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .border(2.dp, if (selected) Color.White else Color.White.copy(alpha = 0.45f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(modifier = Modifier.size(10.dp).background(Color.White, CircleShape))
        }
    }
}

/** A small sample of [selection]: its colour, or the image cropped to fill. */
@Composable
internal fun WallpaperPreview(
    selection: WallpaperSelection,
    shape: Shape,
    modifier: Modifier,
) {
    @Suppress("NAME_SHADOWING")
    val modifier = modifier
        .clip(shape)
        .border(1.dp, Color.White.copy(alpha = 0.3f), shape)
    when (selection) {
        is WallpaperSelection.Solid -> Box(modifier = modifier.background(selection.color))
        is WallpaperSelection.Image -> Image(
            bitmap = selection.bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    }
}

@Composable
private fun AppsSettings(state: LauncherState, surface: Color) {
    val tiles = state.tiles
    val focusMemory = remember { FocusMemory() }
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    SideEffect { focusMemory.onLauncherOrder(tiles) }
    // The first row takes the focus, then the nearest one when the focused App or Input goes away.
    LaunchedEffect(tiles) {
        val target = focusMemory.nearestTile(tiles) ?: return@LaunchedEffect
        requestFocusNextFrame { focusRequesters[target.key] }
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(tiles, key = { tile -> tile.key }) { tile ->
            val isHidden = tile in state.hiddenTiles
            TileVisibilityRow(
                tile = tile,
                isHidden = isHidden,
                surface = surface,
                focusRequester = focusRequesters.getOrPut(tile.key) { FocusRequester() },
                onFocused = { focusMemory.onTileFocused(tile, tiles) },
                onClick = { state.setHidden(tile, hidden = !isHidden) },
            )
        }
    }
}

/** The row of an App or an Input: icon or HDMI symbol, name, "Shown" or "Hidden" and a switch, its content dimmed while Hidden. */
@Composable
private fun TileVisibilityRow(
    tile: Tile,
    isHidden: Boolean,
    surface: Color,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    SettingsRow(
        onClick = onClick,
        focusRequester = focusRequester,
        onFocusChange = { focused -> if (focused) onFocused() },
        selected = isHidden,
    ) {
        Row(
            modifier = Modifier.weight(1f).alpha(if (isHidden) 0.6f else 1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (tile) {
                is App -> Image(
                    bitmap = tile.icon.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                )
                is Input -> Image(
                    painter = painterResource(R.drawable.ic_hdmi),
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                )
            }
            RowLabel(tile.label)
            RowValue(stringResource(if (isHidden) R.string.hidden else R.string.shown))
            VisibilitySwitch(on = !isHidden, surface = surface)
        }
    }
}

/**
 * A switch mark: a white track with the thumb, cut in the panel [surface], on the right when [on];
 * a faint track with a white thumb otherwise.
 */
@Composable
private fun VisibilitySwitch(on: Boolean, surface: Color) {
    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 24.dp)
            .semantics { toggleableState = ToggleableState(on) }
            .background(if (on) Color.White else Color.White.copy(alpha = 0.24f), CircleShape)
            .padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .background(if (on) surface else Color.White, CircleShape),
        )
    }
}

@Composable
fun SettingsAction(
    onClick: () -> Unit,
    focusRequester: FocusRequester,
    /** The color of the gear and its focus frame, legible on the Wallpaper. */
    foreground: Color,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Image(
        painter = painterResource(R.drawable.ic_settings),
        contentDescription = stringResource(R.string.settings),
        colorFilter = ColorFilter.tint(foreground),
        modifier = modifier
            .size(48.dp)
            .remoteInteractive(
                onActivate = onClick,
                focusStyle = { focused -> controlFrame(highlighted = focused, foreground = foreground) },
                focusRequester = focusRequester,
                onFocusChange = { focused -> if (focused) onFocused() },
                mergeDescendants = true,
                enabled = enabled,
            )
            .padding(12.dp),
    )
}
