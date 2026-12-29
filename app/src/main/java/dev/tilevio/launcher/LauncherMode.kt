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

    data class Settings(val level: SettingsLevel) : LauncherMode
}

internal sealed interface SettingsLevel {
    val titleRes: Int

    /** The level that Settings opens on. [returnedFrom] is the deeper level that Back just left, if any. */
    data class Main(val returnedFrom: Deeper? = null) : SettingsLevel {
        override val titleRes get() = R.string.settings
    }

    /** The levels opened from the main one. */
    enum class Deeper(override val titleRes: Int) : SettingsLevel {
        Wallpaper(R.string.wallpaper),
        Apps(R.string.apps),
    }
}
