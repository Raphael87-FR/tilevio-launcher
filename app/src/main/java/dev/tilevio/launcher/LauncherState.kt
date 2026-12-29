package dev.tilevio.launcher

import android.content.ActivityNotFoundException
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.Collator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LauncherState(
    private val dependencies: LauncherDependencies,
    private val scope: CoroutineScope,
) {
    private val ioDispatcher = dependencies.ioDispatcher
    /** The installed Apps, alphabetically. */
    private var catalog: List<App> by mutableStateOf(emptyList())
    private var launcherOrder: List<String> by mutableStateOf(dependencies.launcherOrderStore.packageNames)
    /** Every App, Hidden Apps included, in Launcher order. */
    val apps: List<App> by derivedStateOf { catalog.inLauncherOrder(launcherOrder) }
    private var hiddenPackageNames by mutableStateOf(dependencies.appVisibilityStore.hiddenPackageNames)
    val visibleApps: List<App> by derivedStateOf {
        apps.filterNot { app -> app.componentName.packageName in hiddenPackageNames }
    }
    val hiddenApps: List<App> by derivedStateOf {
        apps.filter { app -> app.componentName.packageName in hiddenPackageNames }
    }
    private var movingAppKey: String? by mutableStateOf(null)
    /** The App whose Tile the remote moves, if any. */
    val movingApp: App? by derivedStateOf { apps.find { app -> app.key == movingAppKey } }
    private var orderBeforeMove: List<String> = emptyList()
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
            // A move whose App went away does not come back with it.
            if (movingAppKey != null && movingApp == null) cancelMove()
        }
    }

    fun setHidden(app: App, hidden: Boolean) {
        dependencies.appVisibilityStore.setHidden(app.componentName.packageName, hidden)
        hiddenPackageNames = dependencies.appVisibilityStore.hiddenPackageNames
    }

    /** Hides [app] and says where to show it again. */
    fun hide(app: App) {
        setHidden(app, hidden = true)
        show(LauncherMessage.AppHidden(app.label))
    }

    /** Lifts the Tile of [app], so that [move] carries it until [commitMove] or [cancelMove]. */
    fun startMove(app: App) {
        movingAppKey = app.key
        orderBeforeMove = launcherOrder
    }

    /**
     * Moves the lifted Tile by [offset] places among the visible Tiles, clamped to the grid.
     * Hidden Apps keep their slots; the visible slots are refilled with the new visible sequence.
     */
    fun move(offset: Int) {
        val app = movingApp ?: return
        val visible = visibleApps.toMutableList()
        val from = visible.indexOf(app)
        val to = (from + offset).coerceIn(0, visible.lastIndex)
        if (to == from) return
        visible.add(to, visible.removeAt(from))
        val refilled = visible.iterator()
        launcherOrder = apps.map { current ->
            if (current.componentName.packageName in hiddenPackageNames) current else refilled.next()
        }.map { current -> current.componentName.packageName }
    }

    /** Stores the order of the move, without the Apps that are no longer installed; a move that changed nothing stores nothing. */
    fun commitMove() {
        if (movingAppKey == null) return
        movingAppKey = null
        val packageNames = apps.map { app -> app.componentName.packageName }
        if (packageNames == catalog.inLauncherOrder(orderBeforeMove).map { app -> app.componentName.packageName }) {
            launcherOrder = orderBeforeMove
            return
        }
        launcherOrder = packageNames
        dependencies.launcherOrderStore.store(launcherOrder)
    }

    /** Restores the order from before the move. */
    fun cancelMove() {
        if (movingAppKey == null) return
        movingAppKey = null
        launcherOrder = orderBeforeMove
    }

    fun launch(app: App) {
        if (!dependencies.appLauncher.launch(app)) {
            show(LauncherMessage.LaunchFailure(app.label))
            refresh()
        }
    }

    /** Starts the TV's system settings with [start], or shows a message when no activity handles them. */
    fun openTvSettings(start: () -> Unit) {
        try {
            start()
        } catch (_: ActivityNotFoundException) {
            show(LauncherMessage.TvSettingsFailure)
        } catch (_: SecurityException) {
            show(LauncherMessage.TvSettingsFailure)
        }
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
            ?: left.componentName.packageName.compareTo(right.componentName.packageName)
    }
}

/** The Apps of [order] first, in that order, then the others in their current order. */
private fun List<App>.inLauncherOrder(order: List<String>): List<App> {
    val byPackageName = associateBy { app -> app.componentName.packageName }
    val ordered = order.distinct().mapNotNull(byPackageName::get)
    val orderedPackageNames = order.toSet()
    return ordered + filterNot { app -> app.componentName.packageName in orderedPackageNames }
}

sealed interface LauncherMessage {
    data class LaunchFailure(val appLabel: String) : LauncherMessage
    data class AppHidden(val appLabel: String) : LauncherMessage
    data object WallpaperImportFailure : LauncherMessage
    data object TvSettingsFailure : LauncherMessage
}
