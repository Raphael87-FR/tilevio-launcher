package dev.tilevio.launcher

/** What a Tile of the grid shows and opens. */
sealed interface Tile {
    val label: String

    /** Identifies the Tile among those on screen. */
    val key: String

    /** The identity to store, as the Launcher order does. */
    val id: String
}
