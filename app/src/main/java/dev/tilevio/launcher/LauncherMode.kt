package dev.tilevio.launcher

import androidx.compose.ui.geometry.Rect

/** What the remote controls, one thing at a time. [LauncherState] decides every change of mode. */
internal sealed interface LauncherMode {
    /** The Tiles and the settings gear. */
    data object Tiles : LauncherMode

    /** The Tile Menu of an App, by its key, opened under [anchor], the bounds of its Tile in the root. */
    data class TileMenu(val appKey: String, val anchor: Rect) : LauncherMode

    /** The place of an App's Tile. [order] is the Launcher order so far, stored only when the move is committed. */
    data class Move(val appKey: String, val order: List<String>) : LauncherMode

    /** Settings at [level]. [returnedFrom] is the deeper level that Back, or a saved color, just left, if any. */
    data class Settings(val level: SettingsLevel, val returnedFrom: SettingsLevel? = null) : LauncherMode
}

/** The levels of Settings. Back leaves a level for its [parent], or closes Settings from the main one. */
internal enum class SettingsLevel(val titleRes: Int, val parent: SettingsLevel?) {
    Main(R.string.settings, parent = null),
    Wallpaper(R.string.wallpaper, parent = Main),
    Apps(R.string.apps, parent = Main),

    /** The sliders of the solid Wallpaper. */
    Color(R.string.wallpaper_color, parent = Wallpaper),
}
