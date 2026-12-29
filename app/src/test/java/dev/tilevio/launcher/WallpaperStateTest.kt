package dev.tilevio.launcher

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallpaperStateTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val wallpaperStore = SharedPreferencesWallpaperStore(context)
    private val scope = CoroutineScope(Job() + Dispatchers.Main.immediate)
    private val backgroundDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var importFailures = 0

    @After
    fun tearDown() {
        scope.cancel()
        backgroundDispatcher.close()
    }

    @Test
    fun solidWallpaperIsShownBeforeAnyBackgroundRead() {
        SharedPreferencesWallpaperStore(context).select(Wallpaper.ForestGreen)

        val state = wallpaperState(
            store = SharedPreferencesWallpaperStore(context),
            ioDispatcher = NeverRunningDispatcher,
        )

        assertEquals(WallpaperSelection.Solid(Wallpaper.ForestGreen), state.selected)
    }

    @Test
    fun imageDecodedDuringThisProcessIsShownBeforeAnyBackgroundRead() {
        val imported = storeImage(Color.RED)

        val state = wallpaperState(ioDispatcher = NeverRunningDispatcher)

        assertSame(imported.bitmap, (state.selected as WallpaperSelection.Image).bitmap)
    }

    @Test
    fun storedImageIsDecodedOffTheMainThread() {
        storeImage(Color.RED)
        val restoredStore = SharedPreferencesWallpaperStore(context)
        val readThreads = CopyOnWriteArrayList<Thread>()
        val state = wallpaperState(
            store = object : WallpaperStore by restoredStore {
                override val selection: WallpaperSelection
                    get() = restoredStore.selection.also { readThreads += Thread.currentThread() }
            },
            ioDispatcher = backgroundDispatcher,
        )

        assertEquals(null, state.selected)

        waitUntil { state.selected != null }

        assertColorNear(Color.RED, (state.selected as WallpaperSelection.Image).bitmap.getPixel(0, 0))
        assertNotEquals(Looper.getMainLooper().thread, readThreads.single())
    }

    @Test
    fun selectingAWallpaperAppliesAndStoresIt() {
        val state = wallpaperState()

        state.select(WallpaperSelection.Solid(Wallpaper.InkBlue))

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.selected)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun previewedWallpaperIsDisplayedWithoutBeingSelected() {
        val state = wallpaperState()

        state.preview(WallpaperSelection.Solid(Wallpaper.InkBlue))

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.displayed)
        assertEquals(WallpaperSelection.Solid(Wallpaper.Charcoal), state.selected)
        assertEquals(WallpaperSelection.Solid(Wallpaper.Charcoal), SharedPreferencesWallpaperStore(context).selection)

        state.preview(null)

        assertEquals(WallpaperSelection.Solid(Wallpaper.Charcoal), state.displayed)
    }

    @Test
    fun importedImageCanBeSelectedAgainAfterASolidWallpaper() {
        storeImage(Color.RED)
        val state = wallpaperState(store = SharedPreferencesWallpaperStore(context))
        state.select(WallpaperSelection.Solid(Wallpaper.ForestGreen))

        state.loadImportedImage()
        val image = checkNotNull(state.importedImage)
        assertColorNear(Color.RED, image.bitmap.getPixel(0, 0))
        state.select(WallpaperChoice.ImportedImage)

        assertSame(image, state.selected)
        assertSame(image, state.displayed)
        val stored = SharedPreferencesWallpaperStore(context).selection as WallpaperSelection.Image
        assertColorNear(Color.RED, stored.bitmap.getPixel(0, 0))
    }

    @Test
    fun importingAnImageMakesItTheImportedImage() {
        val state = wallpaperState()
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))

        state.importImage(document.uri, width = 1920, height = 1080)

        assertSame(state.selected, state.importedImage)
    }

    @Test
    fun importingAnImageAppliesItBoundedToTheRequestedSize() {
        val image = solidImage(3840, 2160, Color.RED)
        val document = registerTestImage(context, "content://example/wallpaper", image)
        val state = wallpaperState()

        state.importImage(document.uri, width = 1920, height = 1080)

        val wallpaper = state.selected as WallpaperSelection.Image
        assertEquals(1920, wallpaper.bitmap.width)
        assertEquals(1080, wallpaper.bitmap.height)
        assertEquals(Color.RED, wallpaper.bitmap.getPixel(960, 540))
        assertEquals(0, importFailures)
    }

    @Test
    fun solidWallpaperSelectedDuringAnImageImportStaysApplied() {
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        val state = wallpaperState()
        document.onOpen = { state.select(WallpaperSelection.Solid(Wallpaper.InkBlue)) }

        state.importImage(document.uri, width = 1920, height = 1080)

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.selected)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun solidWallpaperSelectedBeforeAStoredImageIsAppliedStaysApplied() {
        val imageStored = CountDownLatch(1)
        val applyImage = CountDownLatch(1)
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        val state = wallpaperState(
            store = object : WallpaperStore by wallpaperStore {
                override fun importImage(uri: Uri, width: Int, height: Int) =
                    wallpaperStore.importImage(uri, width, height).also {
                        imageStored.countDown()
                        check(applyImage.await(5, TimeUnit.SECONDS))
                    }
            },
            ioDispatcher = backgroundDispatcher,
        )

        state.importImage(document.uri, width = 1920, height = 1080)
        check(imageStored.await(5, TimeUnit.SECONDS))
        state.select(WallpaperSelection.Solid(Wallpaper.InkBlue))
        applyImage.countDown()
        (backgroundDispatcher.executor as ExecutorService).submit {}.get(5, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.selected)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun imageImportCompletingAfterTheActivityIsRecreatedIsShown() {
        val imports = importBlockedInStore()
        val previousScope = CoroutineScope(Job() + Dispatchers.Main.immediate)
        val previousState = wallpaperState(
            ioDispatcher = backgroundDispatcher,
            scope = previousScope,
        )
        previousState.importImage(imports.document.uri, width = 1920, height = 1080)
        check(imports.started.await(5, TimeUnit.SECONDS))
        previousScope.cancel()
        val state = wallpaperState()

        imports.finish()

        assertColorNear(Color.RED, (state.selected as WallpaperSelection.Image).bitmap.getPixel(0, 0))
    }

    @Test
    fun solidWallpaperSelectedAfterTheActivityIsRecreatedWinsOverTheEarlierImport() {
        val imports = importBlockedInStore()
        val previousScope = CoroutineScope(Job() + Dispatchers.Main.immediate)
        val previousState = wallpaperState(
            ioDispatcher = backgroundDispatcher,
            scope = previousScope,
        )
        previousState.importImage(imports.document.uri, width = 1920, height = 1080)
        check(imports.started.await(5, TimeUnit.SECONDS))
        previousScope.cancel()
        val state = wallpaperState()
        state.select(WallpaperSelection.Solid(Wallpaper.InkBlue))

        imports.finish()

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.selected)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun changeOfTheStoreSupersedesTheStoredImageStillBeingDecoded() {
        storeImage(Color.RED)
        val restoredStore = SharedPreferencesWallpaperStore(context)
        val decoded = CountDownLatch(1)
        val showDecoded = CountDownLatch(1)
        val state = wallpaperState(
            store = object : WallpaperStore by restoredStore {
                override val selection: WallpaperSelection
                    get() = restoredStore.selection.also {
                        decoded.countDown()
                        check(showDecoded.await(5, TimeUnit.SECONDS))
                    }
            },
            ioDispatcher = backgroundDispatcher,
        )
        check(decoded.await(5, TimeUnit.SECONDS))

        restoredStore.select(Wallpaper.InkBlue)
        showDecoded.countDown()
        (backgroundDispatcher.executor as ExecutorService).submit {}.get(5, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.selected)
    }

    @Test
    fun stateStopsWatchingTheStoreWhenItsScopeEnds() {
        val watchers = CopyOnWriteArrayList<() -> Unit>()
        val watchedStore = object : WallpaperStore by wallpaperStore {
            override fun watchSelection(onChange: () -> Unit): () -> Unit {
                val unwatch = wallpaperStore.watchSelection(onChange)
                watchers += onChange
                return { watchers -= onChange; unwatch() }
            }
        }
        val stateScope = CoroutineScope(Job() + Dispatchers.Main.immediate)
        wallpaperState(store = watchedStore, scope = stateScope)
        assertEquals(1, watchers.size)

        stateScope.cancel()

        assertEquals(0, watchers.size)
    }

    @Test
    fun failedImageImportIsReportedAndKeepsThePreviousWallpaper() {
        wallpaperStore.select(Wallpaper.InkBlue)
        val document = registerInvalidImage(context, "content://example/invalid")
        val state = wallpaperState()

        state.importImage(document.uri, width = 1920, height = 1080)

        assertEquals(1, importFailures)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.selected)
    }

    @Test
    fun failedSecondImportIsReportedAndKeepsThePreviousImage() {
        val previous = storeImage(Color.RED)
        val document = registerInvalidImage(context, "content://example/invalid")
        val state = wallpaperState()

        state.importImage(document.uri, width = 1920, height = 1080)

        assertEquals(1, importFailures)
        assertSame(previous.bitmap, (state.selected as WallpaperSelection.Image).bitmap)
        val stored = SharedPreferencesWallpaperStore(context).selection as WallpaperSelection.Image
        assertColorNear(Color.RED, stored.bitmap.getPixel(0, 0))
    }

    @Test
    fun previewOfTheImportedImageFollowsALaterImport() {
        storeImage(Color.RED)
        val state = wallpaperState()
        state.preview(WallpaperChoice.ImportedImage)
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.GREEN))

        state.importImage(document.uri, width = 1920, height = 1080)

        assertColorNear(Color.GREEN, (state.displayed as WallpaperSelection.Image).bitmap.getPixel(0, 0))
    }

    @Test
    fun failureOfAnImportSupersededByALaterChoiceIsNotReported() {
        val imports = importBlockedInStore(registerInvalidImage(context, "content://example/invalid"))
        val state = wallpaperState(ioDispatcher = backgroundDispatcher)
        state.importImage(imports.document.uri, width = 1920, height = 1080)
        check(imports.started.await(5, TimeUnit.SECONDS))
        state.select(WallpaperSelection.Solid(Wallpaper.InkBlue))

        imports.finish()

        assertEquals(0, importFailures)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.selected)
    }

    private fun storeImage(color: Int): WallpaperSelection.Image {
        val document = registerTestImage(context, "content://example/stored", solidImage(4, 4, color))
        return checkNotNull(wallpaperStore.importImage(document.uri, width = 1920, height = 1080))
    }

    /** An import that stays in the store, once under way, until [BlockedImport.finish]. */
    private fun importBlockedInStore(
        document: TestDocument =
            registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED)),
    ): BlockedImport {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        document.onOpen = {
            started.countDown()
            check(release.await(5, TimeUnit.SECONDS))
        }
        return BlockedImport(document, started, release)
    }

    private inner class BlockedImport(
        val document: TestDocument,
        val started: CountDownLatch,
        private val release: CountDownLatch,
    ) {
        /** Lets the import complete in the store, then runs what it posted to the main thread. */
        fun finish() {
            release.countDown()
            (backgroundDispatcher.executor as ExecutorService).submit {}.get(5, TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Condition not met" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun wallpaperState(
        store: WallpaperStore = wallpaperStore,
        ioDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
        scope: CoroutineScope = this.scope,
    ) = WallpaperState(
        store = store,
        ioDispatcher = ioDispatcher,
        scope = scope,
        onImportFailure = { importFailures++ },
    )

    /** Never runs background work, so that a test sees only what is known on the first frame. */
    private object NeverRunningDispatcher : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = Unit
    }
}
