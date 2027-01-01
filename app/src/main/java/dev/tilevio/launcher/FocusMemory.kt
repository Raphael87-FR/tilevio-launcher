package dev.tilevio.launcher

/**
 * Remembers which Tile had the remote focus, and derives from the Launcher order which one gets it back.
 * Orders given to it include the Hidden Apps, so that a Hidden App still has a place among the Tiles.
 */
internal class FocusMemory {
    private var lastFocusedId: String? = null
    /** The ids of the latest Launcher order that has the last focused Tile, which may have gone away since. */
    private var order: List<String> = emptyList()
    private var prefersGear = false

    fun onTileFocused(tile: Tile, tiles: List<Tile>) {
        lastFocusedId = tile.id
        order = tiles.map { it.id }
        prefersGear = false
    }

    fun onLauncherOrder(tiles: List<Tile>) {
        val ids = tiles.map { it.id }
        if (lastFocusedId in ids) order = ids
    }

    /** Sends the focus to the settings gear until a Tile gains it. */
    fun preferGear() {
        prefersGear = true
    }

    /** The Tile that gets the focus back, or null for the settings gear. */
    fun target(visibleTiles: List<Tile>): Tile? = if (prefersGear) null else nearestTile(visibleTiles)

    /**
     * The last focused Tile if it is among [visibleTiles], or else the one that follows its place, or else the one
     * that precedes it. The first Tile when no Tile had the focus yet.
     */
    fun nearestTile(visibleTiles: List<Tile>): Tile? {
        val byId = visibleTiles.associateBy { it.id }
        val place = order.indexOf(lastFocusedId)
        if (place < 0) return visibleTiles.firstOrNull()
        return order.drop(place).firstNotNullOfOrNull(byId::get)
            ?: order.take(place).asReversed().firstNotNullOfOrNull(byId::get)
            ?: visibleTiles.firstOrNull()
    }
}
