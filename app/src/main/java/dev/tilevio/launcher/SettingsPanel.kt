package dev.tilevio.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PanelInset = 32.dp
private val RowInset = 12.dp
private val PanelDetail = Color(0xFFABABAB)
private val PanelDivider = Color(0xFF343434)
private val PanelTitleStyle = TextStyle(color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Medium)
private val RowLabelStyle = TextStyle(color = Color.White, fontSize = 20.sp)
private val DetailStyle = TextStyle(color = PanelDetail, fontSize = 15.sp)

internal enum class SettingsLevel(val titleRes: Int) {
    Main(R.string.settings),
    Apps(R.string.apps),
}

@Composable
internal fun SettingsPanel(
    state: LauncherState,
    level: SettingsLevel,
    restoreAppsFocus: Boolean,
    onOpenApps: () -> Unit,
    onPickWallpaperImage: () -> Unit,
    isDefaultHome: Boolean,
    onActivateDefaultHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth(1f / 3)
            .fillMaxHeight()
            .background(RemoteTokens.SettingsPanelSurface),
    ) {
        BasicText(
            text = stringResource(level.titleRes),
            modifier = Modifier.padding(start = PanelInset, top = 32.dp, end = PanelInset, bottom = 20.dp),
            style = PanelTitleStyle,
        )
        if (level == SettingsLevel.Apps) {
            AppsSettings(state)
        } else {
            MainSettings(
                state = state,
                restoreAppsFocus = restoreAppsFocus,
                onOpenApps = onOpenApps,
                onPickWallpaperImage = onPickWallpaperImage,
                isDefaultHome = isDefaultHome,
                onActivateDefaultHome = onActivateDefaultHome,
            )
        }
    }
}

@Composable
private fun ColumnScope.MainSettings(
    state: LauncherState,
    restoreAppsFocus: Boolean,
    onOpenApps: () -> Unit,
    onPickWallpaperImage: () -> Unit,
    isDefaultHome: Boolean,
    onActivateDefaultHome: () -> Unit,
) {
    val activationFocusRequester = remember { FocusRequester() }
    val appsFocusRequester = remember { FocusRequester() }
    LaunchedEffect(isDefaultHome, restoreAppsFocus) {
        val focusRequester = when {
            restoreAppsFocus -> appsFocusRequester
            !isDefaultHome -> activationFocusRequester
            else -> return@LaunchedEffect
        }
        withFrameNanos { }
        focusRequester.requestFocus()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PanelInset - RowInset)
            .padding(top = 12.dp, bottom = 16.dp),
    ) {
        WallpaperSettings(
            selection = state.wallpaper,
            requestInitialFocus = isDefaultHome && !restoreAppsFocus,
            onSelectWallpaper = state::selectWallpaper,
            onChooseImage = { state.chooseWallpaperImage(onPickWallpaperImage) },
        )
        SettingsDivider(Modifier.padding(top = 16.dp))
        val hiddenCount = state.hiddenApps.size
        SettingsRow(
            modifier = Modifier.remoteInteractive(
                onActivate = onOpenApps,
                focusStyle = { focused -> controlFrame(highlighted = focused) },
                focusRequester = appsFocusRequester,
                mergeDescendants = true,
            ),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(text = stringResource(R.string.apps), style = RowLabelStyle)
                BasicText(
                    text = pluralStringResource(R.plurals.hidden_app_count, hiddenCount, hiddenCount),
                    style = DetailStyle,
                )
            }
            SettingsIcon(R.drawable.ic_chevron_right)
        }
        SettingsDivider()
        if (isDefaultHome) {
            SettingsRow {
                BasicText(
                    text = stringResource(R.string.default_home_active),
                    modifier = Modifier.weight(1f),
                    style = RowLabelStyle.copy(color = PanelDetail),
                )
                SettingsIcon(R.drawable.ic_check)
            }
        } else {
            SettingsRow(
                modifier = Modifier.remoteInteractive(
                    onActivate = onActivateDefaultHome,
                    focusStyle = { focused -> controlFrame(highlighted = focused) },
                    focusRequester = activationFocusRequester,
                    mergeDescendants = true,
                ),
            ) {
                BasicText(
                    text = stringResource(R.string.set_default_home),
                    modifier = Modifier.weight(1f),
                    style = RowLabelStyle,
                )
                SettingsIcon(R.drawable.ic_chevron_right)
            }
        }
    }
    BasicText(
        text = stringResource(R.string.version, BuildConfig.VERSION_NAME),
        modifier = Modifier.padding(horizontal = PanelInset, vertical = 24.dp),
        style = DetailStyle,
    )
}

@Composable
private fun AppsSettings(state: LauncherState) {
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
        contentPadding = PaddingValues(horizontal = PanelInset - RowInset, vertical = 12.dp),
    ) {
        itemsIndexed(state.apps, key = { _, app -> app.key }) { index, app ->
            if (index > 0) SettingsDivider()
            val isHidden = app in state.hiddenApps
            AppVisibilityOption(
                app = app,
                isHidden = isHidden,
                focusRequester = firstAppFocusRequester.takeIf { index == 0 },
                onClick = { state.setHidden(app, hidden = !isHidden) },
            )
        }
    }
}

@Composable
private fun AppVisibilityOption(
    app: App,
    isHidden: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    val visibility = stringResource(if (isHidden) R.string.hidden else R.string.shown)
    SettingsRow(
        modifier = Modifier
            .remoteInteractive(
                onActivate = onClick,
                focusStyle = { focused -> controlFrame(highlighted = focused) },
                focusRequester = focusRequester,
                selected = isHidden,
                mergeDescendants = true,
            )
            .semantics { stateDescription = visibility },
    ) {
        Image(
            bitmap = app.icon.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(40.dp),
        )
        BasicText(
            text = app.label,
            modifier = Modifier.weight(1f),
            style = RowLabelStyle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        SettingsIcon(if (isHidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility)
    }
}

@Composable
private fun WallpaperSettings(
    selection: WallpaperSelection?,
    requestInitialFocus: Boolean,
    onSelectWallpaper: (Wallpaper) -> Unit,
    onChooseImage: () -> Unit,
) {
    val wallpaperFocusRequester = remember { FocusRequester() }
    val selectedWallpaper = (selection as? WallpaperSelection.Solid)?.wallpaper
    val selectedImage = (selection as? WallpaperSelection.Image)?.bitmap
    // A stored image can receive focus before its bitmap is ready.
    LaunchedEffect(requestInitialFocus, selectedWallpaper) {
        if (requestInitialFocus) {
            withFrameNanos { }
            wallpaperFocusRequester.requestFocus()
        }
    }
    var focusedWallpaper by remember { mutableStateOf<Wallpaper?>(null) }

    Column(
        modifier = Modifier.padding(horizontal = RowInset),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = stringResource(R.string.wallpaper),
                modifier = Modifier.weight(1f),
                style = RowLabelStyle.copy(fontWeight = FontWeight.Medium),
            )
            val labelRes = focusedWallpaper?.labelRes ?: selectedWallpaper?.labelRes
                ?: R.string.custom_wallpaper.takeIf { selectedImage != null }
            if (labelRes != null) {
                BasicText(text = stringResource(labelRes), style = DetailStyle)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Wallpaper.entries.forEach { wallpaper ->
                WallpaperSwatch(
                    wallpaper = wallpaper,
                    isSelected = wallpaper == selectedWallpaper,
                    focusRequester = wallpaperFocusRequester.takeIf { wallpaper == selectedWallpaper },
                    onFocusChange = { focused ->
                        if (focused) focusedWallpaper = wallpaper
                        else if (focusedWallpaper == wallpaper) focusedWallpaper = null
                    },
                    onClick = { onSelectWallpaper(wallpaper) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    val imageLabel = stringResource(R.string.choose_wallpaper_image)
    SettingsRow(
        modifier = Modifier
            .padding(top = 4.dp)
            .focusProperties { if (selectedWallpaper != null) up = wallpaperFocusRequester }
            .remoteInteractive(
                onActivate = onChooseImage,
                focusStyle = { focused -> controlFrame(highlighted = focused) },
                focusRequester = wallpaperFocusRequester.takeIf { selectedWallpaper == null },
                selected = selectedImage != null,
                mergeDescendants = true,
            ),
    ) {
        BasicText(
            text = imageLabel,
            modifier = Modifier.weight(1f),
            style = RowLabelStyle,
        )
        Box(
            modifier = Modifier.testTag("wallpaper-image-preview"),
            contentAlignment = Alignment.CenterEnd,
        ) {
            if (selectedImage == null) {
                SettingsIcon(R.drawable.ic_photo)
            } else {
                Image(
                    bitmap = selectedImage.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(width = 48.dp, height = 28.dp).clip(RoundedCornerShape(4.dp)),
                )
            }
        }
    }
}

@Composable
private fun WallpaperSwatch(
    wallpaper: Wallpaper,
    isSelected: Boolean,
    focusRequester: FocusRequester?,
    onFocusChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(wallpaper.labelRes)
    Box(
        modifier = modifier
            .aspectRatio(3f / 2)
            .remoteInteractive(
                onActivate = onClick,
                focusStyle = { focused ->
                    controlFrame(highlighted = focused, restingBorder = true, surface = wallpaper.color)
                },
                focusRequester = focusRequester,
                onFocusChange = onFocusChange,
                selected = isSelected,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (isSelected) {
            Image(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
        }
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

@Composable
private fun SettingsRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .padding(horizontal = RowInset, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun SettingsDivider(modifier: Modifier = Modifier) {
    Box(modifier.padding(horizontal = RowInset).fillMaxWidth().height(1.dp).background(PanelDivider))
}

@Composable
private fun SettingsIcon(resource: Int) {
    Image(
        painter = painterResource(resource),
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        colorFilter = ColorFilter.tint(PanelDetail),
    )
}
