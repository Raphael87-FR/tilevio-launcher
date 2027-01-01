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

/** The Apps, their Launcher order, and the [mode], whose every transition is decided here. */
internal class LauncherState(
    private val dependencies: LauncherDependencies,
    private val scope: CoroutineScope,
) {
    private val ioDispatcher = dependencies.ioDispatcher
    var mode: LauncherMode by mutableStateOf(LauncherMode.Tiles)
        private set
    /** The installed Apps, alphabetically. */
    private var catalog: List<App> by mutableStateOf(emptyList())
    private var launcherOrder: List<String> by mutableStateOf(dependencies.launcherOrderStore.packageNames)
    /** Every App, Hidden Apps included, in Launcher order, or in the order of the current move. */
    val apps: List<App> by derivedStateOf {
        catalog.inLauncherOrder((mode as? LauncherMode.Move)?.order ?: launcherOrder)
    }
    private var hiddenPackageNames by mutableStateOf(dependencies.appVisibilityStore.hiddenPackageNames)
    val visibleApps: List<App> by derivedStateOf {
        apps.filterNot { app -> app.packageName in hiddenPackageNames }
    }
    val hiddenApps: List<App> by derivedStateOf {
        apps.filter { app -> app.packageName in hiddenPackageNames }
    }
    var message: LauncherMessage? by mutableStateOf(null)
        private set
    private var loadJob: Job? = null
    private var messageJob: Job? = null

    /** Loads the App catalog and reloads it on package changes until the returned function is called. */
    fun watchCatalog(): () -> Unit {
        val unregister = dependencies.packageChangeEvents.register(::refresh)
        refresh()
        return unregister
    }

    private fun refresh() {
        loadJob?.cancel()
        loadJob = scope.launch {
            val known = catalog
            catalog = withContext(ioDispatcher) { dependencies.launchableApps.load(known).sortedByLabel() }
            leaveModeOfMissingApp()
        }
    }

    /** Ends the Tile Menu or the move of an App that went away, so that it does not come back with it. */
    private fun leaveModeOfMissingApp() {
        val appKey = when (val mode = mode) {
            is LauncherMode.TileMenu -> mode.appKey
            is LauncherMode.Move -> mode.appKey
            LauncherMode.Tiles, is LauncherMode.Settings -> return
        }
        if (apps.none { app -> app.key == appKey }) mode = LauncherMode.Tiles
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

    /** Opens the Tile Menu of [app] under [anchor], the bounds of its Tile, unless something else has the remote or [app] went away. */
    fun openTileMenu(app: App, anchor: Rect) {
        if (mode != LauncherMode.Tiles || visibleApps.none { visible -> visible.key == app.key }) return
        mode = LauncherMode.TileMenu(app.key, anchor)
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
        val app = apps.find { app -> app.key == menu.appKey } ?: return
        mode = LauncherMode.Tiles
        setHidden(app, hidden = true)
        show(LauncherMessage.AppHidden(app.label))
    }

    /** Closes the Tile Menu and opens Android's page for its App with [start], or says that Android refused. */
    fun openInfo(start: (App) -> Unit) {
        val menu = mode as? LauncherMode.TileMenu ?: return
        val app = apps.find { app -> app.key == menu.appKey } ?: return
        mode = LauncherMode.Tiles
        open(LauncherMessage.AppInfoFailure(app.label)) { start(app) }
    }

    /** Lifts the Tile of the Tile Menu, so that [move] carries it until [commitMove], or until [back] or [home] cancels. */
    fun startMove() {
        val menu = mode as? LauncherMode.TileMenu ?: return
        mode = LauncherMode.Move(menu.appKey, launcherOrder)
    }

    /**
     * Moves the lifted Tile by [offset] places among the visible Tiles, clamped to the grid.
     * Hidden Apps keep their slots; the visible slots are refilled with the new visible sequence.
     */
    fun move(offset: Int) {
        val move = mode as? LauncherMode.Move ?: return
        val visible = visibleApps.toMutableList()
        val from = visible.indexOfFirst { app -> app.key == move.appKey }
        val to = (from + offset).coerceIn(0, visible.lastIndex)
        if (to == from) return
        visible.add(to, visible.removeAt(from))
        val refilled = visible.iterator()
        val order = apps.map { current ->
            if (current.packageName in hiddenPackageNames) current else refilled.next()
        }.map { current -> current.packageName }
        mode = move.copy(order = order)
    }

    /** Stores the order of the move, without the Apps that are no longer installed; a move that changed nothing stores nothing. */
    fun commitMove() {
        if (mode !is LauncherMode.Move) return
        val movedApps = apps
        mode = LauncherMode.Tiles
        if (movedApps == apps) return
        launcherOrder = movedApps.map { app -> app.packageName }
        dependencies.launcherOrderStore.store(launcherOrder)
    }

    fun launch(app: App) {
        if (!dependencies.appLauncher.launch(app)) {
            show(LauncherMessage.LaunchFailure(app.label))
            refresh()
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

/** The Apps of [order] first, in that order, then the others in their current order. */
private fun List<App>.inLauncherOrder(order: List<String>): List<App> {
    val byPackageName = associateBy { app -> app.packageName }
    val ordered = order.distinct().mapNotNull(byPackageName::get)
    val orderedPackageNames = order.toSet()
    return ordered + filterNot { app -> app.packageName in orderedPackageNames }
}

sealed interface LauncherMessage {
    data class LaunchFailure(val appLabel: String) : LauncherMessage
    data class AppHidden(val appLabel: String) : LauncherMessage
    data class AppInfoFailure(val appLabel: String) : LauncherMessage
    data object WallpaperImportFailure : LauncherMessage
    data object ImagePickerFailure : LauncherMessage
    data object TvSettingsFailure : LauncherMessage
    data object DefaultHomeFailure : LauncherMessage
}
