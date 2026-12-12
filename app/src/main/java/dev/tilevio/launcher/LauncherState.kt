package dev.tilevio.launcher

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.Collator
import kotlin.coroutines.cancellation.CancellationException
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
    /** Null while a stored image remains to be decoded. */
    var wallpaper: WallpaperSelection? by mutableStateOf(dependencies.wallpaperStore.knownSelection)
        private set
    /** The last imported image, selected or not, once known: see [loadImportedImage]. */
    var importedImage: WallpaperSelection.Image? by mutableStateOf(wallpaper as? WallpaperSelection.Image)
        private set
    private var previewedWallpaper: WallpaperSelection? by mutableStateOf(null)
    /** The Wallpaper on screen: the previewed one, else the selected one. */
    val displayedWallpaper: WallpaperSelection? by derivedStateOf { previewedWallpaper ?: wallpaper }
    var message: LauncherMessage? by mutableStateOf(null)
        private set
    private var loadJob: Job? = null
    private val wallpaperLoadJob = if (wallpaper == null) {
        scope.launch { show(withContext(ioDispatcher) { dependencies.wallpaperStore.selection }) }
    } else {
        null
    }
    private var imageLoadJob: Job? = null
    private var importJob: Job? = null
    private var messageJob: Job? = null

    init {
        // An import outlives the Activity that started it: the store reports it to the Activity that replaced it.
        val unwatchWallpaper = dependencies.wallpaperStore.watchSelection(::showStoredWallpaper)
        scope.coroutineContext[Job]?.invokeOnCompletion { unwatchWallpaper() }
        // A change between the first read of the Wallpaper and the watch above was not reported.
        showStoredWallpaper()
    }

    private fun showStoredWallpaper() {
        scope.launch {
            val selection = dependencies.wallpaperStore.knownSelection ?: return@launch
            wallpaperLoadJob?.cancel()
            show(selection)
        }
    }

    private fun show(selection: WallpaperSelection) {
        wallpaper = selection
        if (selection is WallpaperSelection.Image) {
            importedImage = selection
        }
    }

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

    fun selectWallpaper(wallpaper: Wallpaper) {
        wallpaperLoadJob?.cancel()
        importJob?.cancel()
        dependencies.wallpaperStore.select(wallpaper)
        show(WallpaperSelection.Solid(wallpaper))
    }

    /** Shows [selection] instead of the selected Wallpaper, without selecting it; null shows the selected one again. */
    fun previewWallpaper(selection: WallpaperSelection?) {
        previewedWallpaper = selection
    }

    /** Reads the last imported image into [importedImage], if it is not known yet. */
    fun loadImportedImage() {
        if (importedImage != null || imageLoadJob?.isActive == true) {
            return
        }
        imageLoadJob = scope.launch {
            val image = withContext(ioDispatcher) { dependencies.wallpaperStore.image }
            // An import that completed meanwhile is newer.
            if (importedImage == null) {
                importedImage = image
            }
        }
    }

    fun selectImportedImage() {
        if (importedImage == null) {
            return
        }
        wallpaperLoadJob?.cancel()
        importJob?.cancel()
        // The known image is cached in the store: selecting it decodes nothing.
        show(dependencies.wallpaperStore.selectImage() ?: return)
    }

    fun chooseWallpaperImage(openPicker: () -> Unit) {
        try {
            openPicker()
        } catch (exception: Exception) {
            show(LauncherMessage.WallpaperImportFailure)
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

    fun importWallpaperImage(uri: Uri, width: Int, height: Int) {
        importJob?.cancel()
        importJob = scope.launch {
            try {
                val image = withContext(ioDispatcher) {
                    dependencies.wallpaperStore.importImage(uri = uri, width = width, height = height)
                } ?: return@launch
                wallpaperLoadJob?.cancel()
                show(image)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                show(LauncherMessage.WallpaperImportFailure)
            }
        }
    }

    private fun show(message: LauncherMessage) {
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
