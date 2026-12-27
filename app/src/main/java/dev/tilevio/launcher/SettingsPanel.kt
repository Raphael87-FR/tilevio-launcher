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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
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

internal enum class SettingsLevel(val titleRes: Int) {
    Main(R.string.settings),
    Wallpaper(R.string.wallpaper),
    Apps(R.string.apps),
}

/**
 * The Settings panel at [level]. [returnedFrom] is the deeper level that Back just left,
 * whose row on the main level takes the focus.
 */
@Composable
internal fun SettingsPanel(
    state: LauncherState,
    level: SettingsLevel,
    returnedFrom: SettingsLevel?,
    onOpenLevel: (SettingsLevel) -> Unit,
    onPickWallpaperImage: () -> Unit,
    onOpenTvSettings: () -> Unit,
    isDefaultHome: Boolean,
    onActivateDefaultHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val surface = panelSurface(state.displayedWallpaper)
    Column(
        modifier = modifier
            .fillMaxWidth(1f / 3)
            .fillMaxHeight()
            .background(surface)
            .padding(top = 28.dp),
    ) {
        if (level != SettingsLevel.Main) {
            BasicText(
                text = stringResource(R.string.settings),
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
                returnedFrom = returnedFrom,
                onOpenLevel = onOpenLevel,
                onOpenTvSettings = onOpenTvSettings,
                isDefaultHome = isDefaultHome,
                onActivateDefaultHome = onActivateDefaultHome,
            )
            SettingsLevel.Wallpaper -> WallpaperSettings(
                state = state,
                onPickWallpaperImage = onPickWallpaperImage,
            )
            SettingsLevel.Apps -> AppsSettings(state, surface)
        }
    }
}

/** The surface of the Settings panel and of Tile menus: the Wallpaper on screen, or Charcoal until it is known, mixed with a little white. */
internal fun panelSurface(wallpaper: WallpaperSelection?): Color =
    Color.White.copy(alpha = RemoteTokens.SettingsPanelWhiteMix)
        .compositeOver(wallpaper?.color ?: Wallpaper.Charcoal.color)

@Composable
private fun ColumnScope.MainSettings(
    state: LauncherState,
    returnedFrom: SettingsLevel?,
    onOpenLevel: (SettingsLevel) -> Unit,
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
        withFrameNanos { }
        focusRequester.requestFocus()
    }
    SettingsList(modifier = Modifier.weight(1f)) {
        SettingsRow(
            onClick = { onOpenLevel(SettingsLevel.Wallpaper) },
            focusRequester = wallpaperFocusRequester,
        ) {
            SettingsSummary(stringResource(R.string.wallpaper)) {
                state.wallpaper?.let { selection ->
                    WallpaperPreview(selection, shape = CircleShape, modifier = Modifier.size(14.dp))
                    RowValue(stringResource(selection.labelRes))
                }
            }
            Chevron()
        }
        SettingsRow(
            onClick = { onOpenLevel(SettingsLevel.Apps) },
            focusRequester = appsFocusRequester,
        ) {
            SettingsSummary(stringResource(R.string.apps)) {
                val hiddenCount = state.hiddenApps.size
                RowValue(
                    if (hiddenCount == 0) {
                        stringResource(R.string.all_apps_visible)
                    } else {
                        pluralStringResource(R.plurals.hidden_app_count, hiddenCount, hiddenCount)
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
 * The Wallpaper choices. Focusing one previews it behind the Tiles, OK selects it, and leaving
 * the level shows the selected Wallpaper again.
 */
@Composable
private fun ColumnScope.WallpaperSettings(
    state: LauncherState,
    onPickWallpaperImage: () -> Unit,
) {
    DisposableEffect(state) {
        state.loadImportedImage()
        onDispose { state.previewWallpaper(null) }
    }
    val image = state.importedImage
    val selection = state.wallpaper
    // Until a stored image is known, nothing is selected: the import action takes the focus.
    val focusedChoice: WallpaperSelection? = selection?.takeIf { it !is WallpaperSelection.Image || image != null }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(focusedChoice) {
        withFrameNanos { }
        focusRequester.requestFocus()
    }
    SettingsList(modifier = Modifier.weight(1f)) {
        val choices = Wallpaper.entries.map(WallpaperSelection::Solid) + listOfNotNull(image)
        choices.forEach { choice ->
            val isSelected = choice == selection
            SettingsRow(
                onClick = {
                    when (choice) {
                        is WallpaperSelection.Solid -> state.selectWallpaper(choice.wallpaper)
                        is WallpaperSelection.Image -> state.selectImportedImage()
                    }
                },
                focusRequester = focusRequester.takeIf { choice == focusedChoice },
                onFocusChange = { focused -> if (focused) state.previewWallpaper(choice) },
                selected = isSelected,
            ) {
                WallpaperPreview(
                    choice,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.size(width = 48.dp, height = 27.dp),
                )
                RowLabel(stringResource(choice.labelRes))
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
            onClick = { state.chooseWallpaperImage(onPickWallpaperImage) },
            focusRequester = focusRequester.takeIf { focusedChoice == null },
            onFocusChange = { focused -> if (focused) state.previewWallpaper(null) },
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
    BasicText(
        text = stringResource(R.string.wallpaper_preview_hint),
        modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
        style = TextStyle(color = RemoteTokens.SettingsSecondaryText, fontSize = 14.sp),
    )
}

private val WallpaperSelection.labelRes: Int
    get() = when (this) {
        is WallpaperSelection.Solid -> wallpaper.labelRes
        is WallpaperSelection.Image -> R.string.wallpaper_custom_image
    }

@Composable
private fun SettingsList(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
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
private fun RowValue(text: String) {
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
private fun WallpaperPreview(
    selection: WallpaperSelection,
    shape: Shape,
    modifier: Modifier,
) {
    @Suppress("NAME_SHADOWING")
    val modifier = modifier
        .clip(shape)
        .border(1.dp, Color.White.copy(alpha = 0.3f), shape)
    when (selection) {
        is WallpaperSelection.Solid -> Box(modifier = modifier.background(selection.wallpaper.color))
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
    val firstAppFocusRequester = remember { FocusRequester() }
    val hasApps = state.apps.isNotEmpty()
    LaunchedEffect(hasApps) {
        if (hasApps) {
            withFrameNanos { }
            firstAppFocusRequester.requestFocus()
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(state.apps, key = { _, app -> app.key }) { index, app ->
            val isHidden = app in state.hiddenApps
            AppVisibilityRow(
                app = app,
                isHidden = isHidden,
                surface = surface,
                focusRequester = firstAppFocusRequester.takeIf { index == 0 },
                onClick = { state.setHidden(app, hidden = !isHidden) },
            )
        }
    }
}

/** An App row: icon, name, "Shown" or "Hidden" and a switch, its content dimmed while Hidden. */
@Composable
private fun AppVisibilityRow(
    app: App,
    isHidden: Boolean,
    surface: Color,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    SettingsRow(
        onClick = onClick,
        focusRequester = focusRequester,
        selected = isHidden,
    ) {
        Row(
            modifier = Modifier.weight(1f).alpha(if (isHidden) 0.6f else 1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                bitmap = app.icon.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.size(36.dp),
            )
            RowLabel(app.label)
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
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Image(
        painter = painterResource(R.drawable.ic_settings),
        contentDescription = stringResource(R.string.settings),
        modifier = modifier
            .size(48.dp)
            .remoteInteractive(
                onActivate = onClick,
                focusStyle = { focused -> controlFrame(highlighted = focused) },
                focusRequester = focusRequester,
                mergeDescendants = true,
                enabled = enabled,
            )
            .padding(12.dp),
    )
}
