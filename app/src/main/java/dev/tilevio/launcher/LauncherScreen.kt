package dev.tilevio.launcher

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.OnNewIntentProvider
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.util.Date
import kotlinx.coroutines.delay

@Composable
fun LauncherScreen(dependencies: LauncherDependencies) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val state = remember(dependencies, scope) { LauncherState(dependencies, scope) }
    val wallpaper = remember(state) {
        WallpaperState(
            store = dependencies.wallpaperStore,
            ioDispatcher = dependencies.ioDispatcher,
            scope = scope,
            onImportFailure = { state.show(LauncherMessage.WallpaperImportFailure) },
        )
    }
    val mode = state.mode
    val focusMemory = remember { FocusMemory() }
    var pickedWallpaperImage by remember { mutableStateOf<Uri?>(null) }

    val defaultHome = dependencies.defaultHome
    val activateDefaultHome = rememberDefaultHomeActivator(defaultHome) { start ->
        state.open(LauncherMessage.DefaultHomeFailure, start)
    }
    val pickWallpaperImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickedWallpaperImage = uri
    }

    // Back and Home both leave the level that previews a Wallpaper: ending its preview now lets no frame show it
    // outside that level. From the sliders, Back returns to "Color", which previews the saved color.
    BackHandler {
        wallpaper.preview(wallpaper.savedColor.takeIf { state.isAdjustingColor })
        state.back()
    }
    CloseOnNewIntent {
        wallpaper.preview(null)
        state.home()
    }
    DisposableEffect(state) {
        onDispose(state.watchCatalog())
    }
    val visibleTiles = state.visibleTiles
    // Other elements stay unfocusable under the Settings panel or a Tile menu, which keep the remote focus.
    val isOverlayVisible = mode is LauncherMode.Settings || mode is LauncherMode.TileMenu
    val gridState = rememberLazyGridState()
    val focusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val settingsFocusRequester = remember { FocusRequester() }
    var arrowHeld by remember { mutableStateOf(false) }
    val tiles = state.tiles
    SideEffect {
        focusMemory.onLauncherOrder(tiles)
        // Settings gives the focus back to the gear that opened it.
        if (mode is LauncherMode.Settings) focusMemory.preferGear()
    }

    LaunchedEffect(visibleTiles, isOverlayVisible) {
        if (isOverlayVisible) return@LaunchedEffect
        val target = focusMemory.target(visibleTiles)
        if (target == null) {
            requestFocusNextFrame { settingsFocusRequester }
        } else {
            val index = visibleTiles.indexOf(target)
            // A moved Tile scrolls the grid only when it leaves the screen.
            if (mode !is LauncherMode.Move || !gridState.isFullyVisible(index)) {
                gridState.scrollToItem(index)
            }
            requestFocusNextFrame { focusRequesters[target.key] }
        }
    }

    val foreground = wallpaperForeground(wallpaper.displayed)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                arrowHeld = event.type == KeyEventType.KeyDown && event.key in arrowKeys
                // While a Tile is lifted, the arrows move it instead of the focus, and OK keeps its new place.
                if (state.mode !is LauncherMode.Move) return@onPreviewKeyEvent false
                val offset = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    Key.DirectionUp -> -TileGeometry.COLUMN_COUNT
                    Key.DirectionDown -> TileGeometry.COLUMN_COUNT
                    else -> null
                }
                when {
                    offset != null -> {
                        if (event.type == KeyEventType.KeyDown) state.move(offset)
                        true
                    }
                    event.key in activationKeys -> {
                        if (event.type == KeyEventType.KeyUp) state.commitMove()
                        true
                    }
                    else -> false
                }
            },
    ) {
        LaunchedEffect(pickedWallpaperImage) {
            val uri = pickedWallpaperImage ?: return@LaunchedEffect
            wallpaper.importImage(uri = uri, width = constraints.maxWidth, height = constraints.maxHeight)
            pickedWallpaperImage = null
        }
        when (val currentWallpaper = wallpaper.displayed) {
            is WallpaperSelection.Solid -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(currentWallpaper.color),
            )
            is WallpaperSelection.Image -> Image(
                bitmap = currentWallpaper.bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            null -> Unit
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HomeClock(color = foreground, modifier = Modifier.padding(end = 16.dp))
                SettingsAction(
                    onClick = state::openSettings,
                    focusRequester = settingsFocusRequester,
                    foreground = foreground,
                    // Compose also focuses the gear by itself when nothing else has the focus: only an arrow chooses it.
                    onFocused = { if (arrowHeld) focusMemory.preferGear() },
                    enabled = !isOverlayVisible,
                    modifier = Modifier.focusProperties {
                        val key = focusMemory.nearestTile(visibleTiles)?.key ?: return@focusProperties
                        val isTileVisible = gridState.layoutInfo.visibleItemsInfo.any { item -> item.key == key }
                        if (isTileVisible) {
                            focusRequesters[key]?.let { requester ->
                                down = requester
                                left = requester
                            }
                        }
                    },
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                if (tiles.isEmpty()) {
                    EmptyCatalog(R.string.empty_catalog, color = foreground)
                } else if (visibleTiles.isEmpty()) {
                    EmptyCatalog(R.string.all_tiles_hidden, color = foreground)
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(TileGeometry.COLUMN_COUNT),
                        modifier = Modifier.fillMaxSize(),
                        state = gridState,
                        userScrollEnabled = !isOverlayVisible,
                        contentPadding = PaddingValues(TileGeometry.GridMargin),
                        horizontalArrangement = Arrangement.spacedBy(TileGeometry.GridGutter),
                        verticalArrangement = Arrangement.spacedBy(TileGeometry.GridGutter),
                    ) {
                        itemsIndexed(
                            items = visibleTiles,
                            key = { _, tile -> tile.key },
                        ) { index, tile ->
                            LauncherTile(
                                tile = tile,
                                focusRequester = focusRequesters.getOrPut(tile.key) { FocusRequester() },
                                upFocusRequester = settingsFocusRequester.takeIf { index == 0 },
                                onFocused = { focusMemory.onTileFocused(tile, tiles) },
                                onOpen = { state.launch(tile) },
                                onOpenMenu = { anchor -> state.openTileMenu(tile, anchor) },
                                foreground = foreground,
                                enabled = !isOverlayVisible,
                                lifted = tile.key == (mode as? LauncherMode.Move)?.tileKey,
                            )
                        }
                    }
                }
            }
        }

        if (mode is LauncherMode.Settings) {
            Box(modifier = Modifier.matchParentSize().background(RemoteTokens.SettingsScrim))
            SettingsPanel(
                state = state,
                wallpaper = wallpaper,
                level = mode.level,
                returnedFrom = mode.returnedFrom,
                onPickWallpaperImage = {
                    state.open(LauncherMessage.ImagePickerFailure) { pickWallpaperImage.launch(wallpaperImageTypes) }
                },
                onOpenTvSettings = {
                    state.open(LauncherMessage.TvSettingsFailure) {
                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                },
                isDefaultHome = defaultHome.isActive,
                onActivateDefaultHome = activateDefaultHome,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        if (mode is LauncherMode.TileMenu) {
            val isInput = tiles.any { tile -> tile.key == mode.tileKey && tile is Input }
            TileMenu(
                anchor = mode.anchor,
                surface = panelSurface(wallpaper.displayed),
                onMove = state::startMove,
                onHide = state::hide,
                onInfo = if (isInput) null else {
                    {
                        state.openInfo { app ->
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", app.packageName, null),
                                ),
                            )
                        }
                    }
                },
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (mode is LauncherMode.Move) {
                Notice(stringResource(R.string.tile_move_hint))
            }
            state.message?.let { message ->
                Notice(
                    when (message) {
                        is LauncherMessage.LaunchFailure -> stringResource(R.string.launch_failure, message.appLabel)
                        is LauncherMessage.InputFailure -> stringResource(R.string.input_failure, message.inputLabel)
                        is LauncherMessage.TileHidden -> stringResource(R.string.tile_hidden, message.tileLabel)
                        is LauncherMessage.AppInfoFailure -> stringResource(R.string.app_info_failure, message.appLabel)
                        LauncherMessage.WallpaperImportFailure -> stringResource(R.string.wallpaper_import_failure)
                        LauncherMessage.ImagePickerFailure -> stringResource(R.string.image_picker_failure)
                        LauncherMessage.TvSettingsFailure -> stringResource(R.string.tv_settings_failure)
                        LauncherMessage.DefaultHomeFailure -> stringResource(R.string.default_home_failure)
                    },
                )
            }
        }
    }
}

private val arrowKeys = setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown)

/** A short text at the bottom of the Launcher: a message or the move hint. */
@Composable
private fun Notice(text: String) {
    BasicText(
        text = text,
        modifier = Modifier
            .background(Color(0xFF333333), RoundedCornerShape(8.dp))
            .padding(16.dp),
        style = TextStyle(color = Color.White, fontSize = 18.sp),
    )
}

/** Whether the item at [index] is laid out entirely inside the viewport. */
private fun LazyGridState.isFullyVisible(index: Int): Boolean {
    val item = layoutInfo.visibleItemsInfo.find { info -> info.index == index } ?: return false
    return item.offset.y >= layoutInfo.viewportStartOffset &&
        item.offset.y + item.size.height <= layoutInfo.viewportEndOffset
}

@Composable
private fun CloseOnNewIntent(onNewIntent: () -> Unit) {
    val activity = LocalActivity.current as? OnNewIntentProvider ?: return
    val currentOnNewIntent by rememberUpdatedState(onNewIntent)
    DisposableEffect(activity) {
        val listener = Consumer<Intent> { currentOnNewIntent() }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
}

@Composable
private fun HomeClock(color: Color, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var currentTime by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                currentTime = System.currentTimeMillis()
                delay(60_000 - currentTime % 60_000)
            }
        }
    }

    BasicText(
        text = DateFormat.getTimeFormat(context).format(Date(currentTime)),
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum",
        ),
    )
}

@Composable
private fun EmptyCatalog(messageRes: Int, color: Color) {
    Box(modifier = Modifier.fillMaxSize()) {
        BasicText(
            text = stringResource(messageRes),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(32.dp),
            style = TextStyle(
                color = color,
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
            ),
        )
    }
}
