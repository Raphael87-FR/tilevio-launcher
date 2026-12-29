package dev.tilevio.launcher

/**
 * Remembers which App's Tile had the remote focus, and derives from the Launcher order which Tile gets it back.
 * Orders given to it include the Hidden Apps, so that a Hidden App still has a place among the Tiles.
 */
internal class FocusMemory {
    private var lastFocusedPackageName: String? = null
    /** The package names of the latest Launcher order that has the last focused App, which may be uninstalled since. */
    private var order: List<String> = emptyList()
    private var prefersGear = false

    fun onTileFocused(app: App, apps: List<App>) {
        lastFocusedPackageName = app.packageName
        order = apps.map { it.packageName }
        prefersGear = false
    }

    fun onLauncherOrder(apps: List<App>) {
        val packageNames = apps.map { it.packageName }
        if (lastFocusedPackageName in packageNames) order = packageNames
    }

    /** Sends the focus to the settings gear until a Tile gains it. */
    fun preferGear() {
        prefersGear = true
    }

    /** The App whose Tile gets the focus back, or null for the settings gear. */
    fun target(visibleApps: List<App>): App? = if (prefersGear) null else nearestTile(visibleApps)

    /**
     * The last focused App if it is among [visibleApps], or else the one that follows its place, or else the one
     * that precedes it. The first App when no Tile had the focus yet.
     */
    fun nearestTile(visibleApps: List<App>): App? {
        val byPackageName = visibleApps.associateBy { it.packageName }
        val place = order.indexOf(lastFocusedPackageName)
        if (place < 0) return visibleApps.firstOrNull()
        return order.drop(place).firstNotNullOfOrNull(byPackageName::get)
            ?: order.take(place).asReversed().firstNotNullOfOrNull(byPackageName::get)
            ?: visibleApps.firstOrNull()
    }
}

/** Unlike its key, stays the same when an update changes the activity that opens the App. */
private val App.packageName: String
    get() = componentName.packageName
