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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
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
    var settingsLevel by remember { mutableStateOf<SettingsLevel?>(null) }
    val isSettingsVisible = settingsLevel != null
    var returnedFromLevel by remember { mutableStateOf<SettingsLevel?>(null) }
    var preferGearFocus by remember { mutableStateOf(false) }
    var pickedWallpaperImage by remember { mutableStateOf<Uri?>(null) }
    var tileMenu by remember { mutableStateOf<TileMenuRequest?>(null) }

    val defaultHome = dependencies.defaultHome
    val activateDefaultHome = rememberDefaultHomeActivator(defaultHome)
    val pickWallpaperImage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pickedWallpaperImage = uri
    }

    val closeSettings = {
        if (settingsLevel != null) {
            preferGearFocus = true
            // Leaving now, so that no frame shows a previewed Wallpaper behind the closed panel.
            state.previewWallpaper(null)
            settingsLevel = null
            returnedFromLevel = null
        }
    }
    BackHandler {
        val level = settingsLevel
        if (state.movingApp != null) {
            state.cancelMove()
        } else if (tileMenu != null) {
            tileMenu = null
        } else if (level != null && level != SettingsLevel.Main) {
            state.previewWallpaper(null)
            returnedFromLevel = level
            settingsLevel = SettingsLevel.Main
        } else {
            closeSettings()
        }
    }
    CloseOnNewIntent {
        state.cancelMove()
        tileMenu = null
        closeSettings()
    }
    DisposableEffect(state) {
        onDispose(state.watchCatalog())
    }
    val visibleApps = state.visibleApps
    val tileMenuApp = tileMenu?.let { request -> visibleApps.find { app -> app.key == request.appKey } }
    // Other elements stay unfocusable under the Settings panel or a Tile menu, which keep the remote focus.
    val isOverlayVisible = isSettingsVisible || tileMenuApp != null
    LaunchedEffect(tileMenuApp) {
        // A menu whose App went away does not come back with it.
        if (tileMenuApp == null) tileMenu = null
    }
    val gridState = rememberLazyGridState()
    val focusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val settingsFocusRequester = remember { FocusRequester() }
    var focusedAppKey by remember { mutableStateOf<String?>(null) }
    var focusedIndex by remember { mutableIntStateOf(0) }

    fun preferredTileIndex(): Int {
        val matchingIndex = visibleApps.indexOfFirst { app -> app.key == focusedAppKey }
        return matchingIndex.takeIf { index -> index >= 0 }
            ?: focusedIndex.coerceAtMost(visibleApps.lastIndex)
    }

    LaunchedEffect(visibleApps, isOverlayVisible) {
        if (isOverlayVisible) return@LaunchedEffect
        if (preferGearFocus || visibleApps.isEmpty()) {
            withFrameNanos { }
            settingsFocusRequester.requestFocus()
        } else {
            val index = preferredTileIndex()
            // A moved Tile scrolls the grid only when it leaves the screen.
            if (state.movingApp == null || !gridState.isFullyVisible(index)) {
                gridState.scrollToItem(index)
            }
            withFrameNanos { }
            focusRequesters[visibleApps[index].key]?.requestFocus()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                // While a Tile is lifted, the arrows move it instead of the focus, and OK keeps its new place.
                if (state.movingApp == null) return@onPreviewKeyEvent false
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
            state.importWallpaperImage(uri = uri, width = constraints.maxWidth, height = constraints.maxHeight)
            pickedWallpaperImage = null
        }
        when (val currentWallpaper = state.displayedWallpaper) {
            is WallpaperSelection.Solid -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(currentWallpaper.wallpaper.color),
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
                HomeClock(modifier = Modifier.padding(end = 16.dp))
                SettingsAction(
                    onClick = { settingsLevel = SettingsLevel.Main },
                    focusRequester = settingsFocusRequester,
                    enabled = !isOverlayVisible,
                    modifier = Modifier.focusProperties {
                        val key = visibleApps.getOrNull(preferredTileIndex())?.key ?: return@focusProperties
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
            BoxWithConstraints(modifier = Modifier.weight(1f)) {
                if (state.apps.isEmpty()) {
                    EmptyCatalog(R.string.empty_catalog)
                } else if (visibleApps.isEmpty()) {
                    EmptyCatalog(R.string.all_apps_hidden)
                } else {
                    val rowCount = (visibleApps.size + TileGeometry.COLUMN_COUNT - 1) / TileGeometry.COLUMN_COUNT
                    val tileHeight = TileGeometry.height(TileGeometry.width(maxWidth))
                    val gridHeight = tileHeight * rowCount + TileGeometry.GridGutter * (rowCount - 1)
                    val verticalPadding = ((maxHeight - gridHeight) / 2).coerceAtLeast(TileGeometry.GridMargin)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(TileGeometry.COLUMN_COUNT),
                        modifier = Modifier.fillMaxSize(),
                        state = gridState,
                        userScrollEnabled = !isOverlayVisible,
                        contentPadding = PaddingValues(
                            start = TileGeometry.GridMargin,
                            top = verticalPadding,
                            end = TileGeometry.GridMargin,
                            bottom = verticalPadding,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(TileGeometry.GridGutter),
                        verticalArrangement = Arrangement.spacedBy(TileGeometry.GridGutter),
                    ) {
                        itemsIndexed(
                            items = visibleApps,
                            key = { _, app -> app.key },
                        ) { index, app ->
                            AppTile(
                                app = app,
                                focusRequester = focusRequesters.getOrPut(app.key) { FocusRequester() },
                                upFocusRequester = settingsFocusRequester.takeIf { index == 0 },
                                onFocused = {
                                    preferGearFocus = false
                                    focusedAppKey = app.key
                                    focusedIndex = index
                                },
                                onOpen = { state.launch(app) },
                                onOpenMenu = { anchor -> tileMenu = TileMenuRequest(app.key, anchor) },
                                enabled = !isOverlayVisible,
                                lifted = app.key == state.movingApp?.key,
                            )
                        }
                    }
                }
            }
        }

        settingsLevel?.let { level ->
            Box(modifier = Modifier.matchParentSize().background(RemoteTokens.SettingsScrim))
            SettingsPanel(
                state = state,
                level = level,
                returnedFrom = returnedFromLevel,
                onOpenLevel = { deeperLevel -> settingsLevel = deeperLevel },
                onPickWallpaperImage = { pickWallpaperImage.launch(wallpaperImageTypes) },
                onOpenTvSettings = { state.openTvSettings { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } },
                isDefaultHome = defaultHome.isActive,
                onActivateDefaultHome = activateDefaultHome,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        tileMenu?.let { request ->
            val app = tileMenuApp ?: return@let
            TileMenu(
                anchor = request.anchor,
                surface = panelSurface(state.displayedWallpaper),
                onMove = {
                    tileMenu = null
                    state.startMove(app)
                },
                onHide = {
                    tileMenu = null
                    state.hide(app)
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
            if (state.movingApp != null) {
                BasicText(
                    text = stringResource(R.string.tile_move_hint),
                    modifier = Modifier
                        .background(Color(0xFF333333), RoundedCornerShape(8.dp))
                        .padding(16.dp),
                    style = TextStyle(color = Color.White, fontSize = 18.sp),
                )
            }
            state.message?.let { message ->
                BasicText(
                    text = when (message) {
                        is LauncherMessage.LaunchFailure -> stringResource(R.string.launch_failure, message.appLabel)
                        is LauncherMessage.AppHidden -> stringResource(R.string.app_hidden, message.appLabel)
                        LauncherMessage.WallpaperImportFailure -> stringResource(R.string.wallpaper_import_failure)
                        LauncherMessage.TvSettingsFailure -> stringResource(R.string.tv_settings_failure)
                    },
                    modifier = Modifier
                        .background(Color(0xFF333333), RoundedCornerShape(8.dp))
                        .padding(16.dp),
                    style = TextStyle(color = Color.White, fontSize = 18.sp),
                )
            }
        }
    }
}

/** Whether the item at [index] is laid out entirely inside the viewport. */
private fun LazyGridState.isFullyVisible(index: Int): Boolean {
    val item = layoutInfo.visibleItemsInfo.find { info -> info.index == index } ?: return false
    return item.offset.y >= layoutInfo.viewportStartOffset &&
        item.offset.y + item.size.height <= layoutInfo.viewportEndOffset
}

/** The Tile, by its App's key, whose menu is open under [anchor], its bounds in the root. */
private data class TileMenuRequest(val appKey: String, val anchor: Rect)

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
private fun HomeClock(modifier: Modifier = Modifier) {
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
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum",
        ),
    )
}

@Composable
private fun EmptyCatalog(messageRes: Int) {
    Box(modifier = Modifier.fillMaxSize()) {
        BasicText(
            text = stringResource(messageRes),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(32.dp),
            style = TextStyle(
                color = Color.White,
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
            ),
        )
    }
}
