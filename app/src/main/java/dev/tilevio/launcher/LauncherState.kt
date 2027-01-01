package dev.tilevio.launcher

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import java.text.Collator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Tiles, their Launcher order, and the [mode], whose every transition is decided here. */
internal class LauncherState(
    private val dependencies: LauncherDependencies,
    private val scope: CoroutineScope,
) {
    private val ioDispatcher = dependencies.ioDispatcher
    var mode: LauncherMode by mutableStateOf(LauncherMode.Tiles)
        private set
    /** What the Tiles can show, in the order they have until the first move: the installed Apps, alphabetically, then the Inputs, by port. */
    private var catalog: List<Tile> by mutableStateOf(emptyList())
    private var launcherOrder: List<String> by mutableStateOf(dependencies.launcherOrderStore.tileIds)
    /** Every Tile, those of Hidden Apps included, in Launcher order, or in the order of the current move. */
    val tiles: List<Tile> by derivedStateOf {
        catalog.inLauncherOrder((mode as? LauncherMode.Move)?.order ?: launcherOrder)
    }
    private var hiddenPackageNames by mutableStateOf(dependencies.appVisibilityStore.hiddenPackageNames)
    val visibleTiles: List<Tile> by derivedStateOf {
        tiles.filterNot { tile -> tile.id in hiddenPackageNames }
    }
    /** Every App, Hidden Apps included, in the order of [tiles]. */
    val apps: List<App> by derivedStateOf { tiles.filterIsInstance<App>() }
    val hiddenApps: List<App> by derivedStateOf {
        apps.filter { app -> app.packageName in hiddenPackageNames }
    }
    var message: LauncherMessage? by mutableStateOf(null)
        private set
    private var loadJob: Job? = null
    private var messageJob: Job? = null

    /** Loads the Apps and Inputs and reloads them when they change, until the returned function is called. */
    fun watchCatalog(): () -> Unit {
        val unregisterPackages = dependencies.packageChangeEvents.register(::refresh)
        val unregisterInputs = dependencies.inputSource.register(::refresh)
        refresh()
        return {
            unregisterPackages()
            unregisterInputs()
        }
    }

    private fun refresh() {
        loadJob?.cancel()
        loadJob = scope.launch {
            val known = catalog.filterIsInstance<App>()
            // Apps and Inputs arrive together, so that the focus never starts on an Input while the Apps load.
            catalog = withContext(ioDispatcher) {
                dependencies.launchableApps.load(known).sortedByLabel() + dependencies.inputSource.load()
            }
            leaveModeOfMissingTile()
        }
    }

    /** Ends the Tile Menu or the move of a Tile that went away, so that it does not come back with it. */
    private fun leaveModeOfMissingTile() {
        val tileKey = when (val mode = mode) {
            is LauncherMode.TileMenu -> mode.tileKey
            is LauncherMode.Move -> mode.tileKey
            LauncherMode.Tiles, is LauncherMode.Settings -> return
        }
        if (tiles.none { tile -> tile.key == tileKey }) mode = LauncherMode.Tiles
    }

    /** Opens Settings on its main level, unless the Tile Menu or a move has the remote. */
    fun openSettings() {
        if (mode == LauncherMode.Tiles) mode = LauncherMode.Settings(SettingsLevel.Main)
    }

    /** Whether the sliders have the remote. False as soon as they are left, even while they are still on screen. */
    val isAdjustingColor: Boolean
        get() = (mode as? LauncherMode.Settings)?.level == SettingsLevel.Color

    fun openSettingsLevel(level: SettingsLevel) {
        if (mode is LauncherMode.Settings) mode = LauncherMode.Settings(level)
    }

    /**
     * Opens the Tile Menu of [tile] under [anchor], its bounds, unless something else has the remote or [tile] went away.
     * An Input has no Tile Menu.
     */
    fun openTileMenu(tile: Tile, anchor: Rect) {
        if (tile !is App) return
        if (mode != LauncherMode.Tiles || visibleTiles.none { visible -> visible.key == tile.key }) return
        mode = LauncherMode.TileMenu(tile.key, anchor)
    }

    /** Leaves the current mode by one step: a deeper Settings level for its parent, anything else for the Tiles. */
    fun back() {
        val level = (mode as? LauncherMode.Settings)?.level
        val parent = level?.parent
        mode = if (parent != null) LauncherMode.Settings(parent, returnedFrom = level) else LauncherMode.Tiles
    }

    /** Goes back to the Tiles from any mode. A move under way is cancelled. */
    fun home() {
        mode = LauncherMode.Tiles
    }

    fun setHidden(app: App, hidden: Boolean) {
        dependencies.appVisibilityStore.setHidden(app.packageName, hidden)
        hiddenPackageNames = dependencies.appVisibilityStore.hiddenPackageNames
    }

    /** Hides the App of the Tile Menu and says where to show it again. */
    fun hide() {
        val menu = mode as? LauncherMode.TileMenu ?: return
        val app = apps.find { app -> app.key == menu.tileKey } ?: return
        mode = LauncherMode.Tiles
        setHidden(app, hidden = true)
        show(LauncherMessage.AppHidden(app.label))
    }

    /** Closes the Tile Menu and opens Android's page for its App with [start], or says that Android refused. */
    fun openInfo(start: (App) -> Unit) {
        val menu = mode as? LauncherMode.TileMenu ?: return
        val app = apps.find { app -> app.key == menu.tileKey } ?: return
        mode = LauncherMode.Tiles
        open(LauncherMessage.AppInfoFailure(app.label)) { start(app) }
    }

    /** Lifts the Tile of the Tile Menu, so that [move] carries it until [commitMove], or until [back] or [home] cancels. */
    fun startMove() {
        val menu = mode as? LauncherMode.TileMenu ?: return
        mode = LauncherMode.Move(menu.tileKey, launcherOrder)
    }

    /**
     * Moves the lifted Tile by [offset] places among the visible Tiles, clamped to the grid.
     * Hidden Apps keep their slots; the visible slots are refilled with the new visible sequence.
     */
    fun move(offset: Int) {
        val move = mode as? LauncherMode.Move ?: return
        val visible = visibleTiles.toMutableList()
        val from = visible.indexOfFirst { tile -> tile.key == move.tileKey }
        val to = (from + offset).coerceIn(0, visible.lastIndex)
        if (to == from) return
        visible.add(to, visible.removeAt(from))
        val refilled = visible.iterator()
        val order = tiles.map { current ->
            if (current.id in hiddenPackageNames) current else refilled.next()
        }.map { current -> current.id }
        mode = move.copy(order = order)
    }

    /** Stores the order of the move, without the Tiles that went away; a move that changed nothing stores nothing. */
    fun commitMove() {
        if (mode !is LauncherMode.Move) return
        val movedTiles = tiles
        mode = LauncherMode.Tiles
        if (movedTiles == tiles) return
        launcherOrder = movedTiles.map { tile -> tile.id }
        dependencies.launcherOrderStore.store(launcherOrder)
    }

    /** Opens what [tile] shows, or says that Android refused. */
    fun launch(tile: Tile) {
        when (tile) {
            is App -> if (!dependencies.appLauncher.launch(tile)) {
                show(LauncherMessage.LaunchFailure(tile.label))
                refresh()
            }
            is Input -> if (!dependencies.inputSource.open(tile)) show(LauncherMessage.InputFailure(tile.label))
        }
    }

    /** Opens an activity outside Tilevio with [start], or shows [refusal] when Android refuses. */
    fun open(refusal: LauncherMessage, start: () -> Unit) {
        if (!openExternally(start)) show(refusal)
    }

    /** Shows [message] for a few seconds. */
    fun show(message: LauncherMessage) {
        if (message == this.message) {
            return
        }
        this.message = message
        messageJob?.cancel()
        messageJob = scope.launch {
            delay(4_000)
            this@LauncherState.message = null
        }
    }
}

private fun List<App>.sortedByLabel(): List<App> {
    val collator = Collator.getInstance()
    return sortedWith { left, right ->
        collator.compare(left.label, right.label)
            .takeUnless { result -> result == 0 }
            ?: left.packageName.compareTo(right.packageName)
    }
}

/** The Tiles of [order] first, in that order, then the others in their current order. */
private fun List<Tile>.inLauncherOrder(order: List<String>): List<Tile> {
    val byId = associateBy { tile -> tile.id }
    val ordered = order.distinct().mapNotNull(byId::get)
    val orderedIds = order.toSet()
    return ordered + filterNot { tile -> tile.id in orderedIds }
}

sealed interface LauncherMessage {
    data class LaunchFailure(val appLabel: String) : LauncherMessage
    data class InputFailure(val inputLabel: String) : LauncherMessage
    data class AppHidden(val appLabel: String) : LauncherMessage
    data class AppInfoFailure(val appLabel: String) : LauncherMessage
    data object WallpaperImportFailure : LauncherMessage
    data object ImagePickerFailure : LauncherMessage
    data object TvSettingsFailure : LauncherMessage
    data object DefaultHomeFailure : LauncherMessage
}
