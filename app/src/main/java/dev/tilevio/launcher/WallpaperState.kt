package dev.tilevio.launcher

import android.net.Uri
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The Wallpaper on screen: the selected one, its preview and the image import. [store] alone decides
 * which choice wins; this state only ever shows what the store last selected.
 */
class WallpaperState(
    private val store: WallpaperStore,
    private val ioDispatcher: CoroutineDispatcher,
    private val scope: CoroutineScope,
    private val onImportFailure: () -> Unit,
) {
    /** Null while a stored image remains to be decoded. */
    var selected: WallpaperSelection? by mutableStateOf(null)
        private set
    /** The last imported image, selected or not, once known: see [loadImportedImage]. */
    var importedImage: WallpaperSelection.Image? by mutableStateOf(null)
        private set
    private var previewed: WallpaperChoice? by mutableStateOf(null)
    /** The Wallpaper on screen: the previewed one, else the selected one. */
    val displayed: WallpaperSelection? by derivedStateOf {
        when (val choice = previewed) {
            null -> selected
            is WallpaperSelection.Solid -> choice
            WallpaperChoice.ImportedImage -> importedImage ?: selected
        }
    }
    private var imageLoadJob: Job? = null
    private var importJob: Job? = null

    init {
        // An import outlives the Activity that started it: the store reports it to the Activity that replaced it.
        val unwatch = store.watchSelection { scope.launch { showStoredSelection() } }
        scope.coroutineContext[Job]?.invokeOnCompletion { unwatch() }
        showStoredSelection()
        if (selected == null) {
            scope.launch {
                // Reading the selection decodes it and leaves it known.
                withContext(ioDispatcher) { store.selection }
                showStoredSelection()
            }
        }
    }

    private fun showStoredSelection() {
        val selection = store.knownSelection ?: return
        selected = selection
        if (selection is WallpaperSelection.Image) {
            importedImage = selection
        }
    }

    /** Selects and stores [choice]. The imported image can be selected once it is known. */
    fun select(choice: WallpaperChoice) {
        if (choice == WallpaperChoice.ImportedImage && importedImage == null) {
            return
        }
        // The store ignores a superseded import; cancelling it silences its failure.
        importJob?.cancel()
        when (choice) {
            is WallpaperSelection.Solid -> store.select(choice.wallpaper)
            // The known image is cached in the store: selecting it decodes nothing.
            WallpaperChoice.ImportedImage -> store.selectImage()
        }
        showStoredSelection()
    }

    /** Shows [choice] instead of the selected Wallpaper, without selecting it; null shows the selected one again. */
    fun preview(choice: WallpaperChoice?) {
        previewed = choice
    }

    /** Reads the last imported image into [importedImage], if it is not known yet. */
    fun loadImportedImage() {
        if (importedImage != null || imageLoadJob?.isActive == true) {
            return
        }
        imageLoadJob = scope.launch {
            val image = withContext(ioDispatcher) { store.image }
            // An import that completed meanwhile is newer.
            if (importedImage == null) {
                importedImage = image
            }
        }
    }

    /** Opens the image picker with [openPicker], or reports an import failure when it cannot open. */
    fun chooseImage(openPicker: () -> Unit) {
        try {
            openPicker()
        } catch (exception: Exception) {
            onImportFailure()
        }
    }

    /** Imports and selects the image at [uri], bounded to a [width] x [height] screen, unless a later choice is made. */
    fun importImage(uri: Uri, width: Int, height: Int) {
        importJob?.cancel()
        importJob = scope.launch {
            try {
                withContext(ioDispatcher) { store.importImage(uri = uri, width = width, height = height) }
                showStoredSelection()
            } catch (exception: Exception) {
                // A cancelled import still throws its own failure.
                ensureActive()
                onImportFailure()
            }
        }
    }
}
