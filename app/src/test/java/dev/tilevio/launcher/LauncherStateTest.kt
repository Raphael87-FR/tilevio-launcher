package dev.tilevio.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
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
class LauncherStateTest {
    private val launchableApps = FakeLaunchableApps()
    private val appLauncher = FakeAppLauncher()
    private val appVisibilityStore = FakeAppVisibilityStore()
    private val launcherOrderStore = FakeLauncherOrderStore()
    private val packageChangeEvents = FakePackageChangeEvents()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val wallpaperStore = SharedPreferencesWallpaperStore(context)
    private val scope = CoroutineScope(Job() + Dispatchers.Main.immediate)

    private val backgroundDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @After
    fun tearDown() {
        scope.cancel()
        backgroundDispatcher.close()
    }

    @Test
    fun catalogIsPresentedAlphabetically() {
        launchableApps.apps = listOf(
            app("Zulu", "zulu"),
            app("Bravo", "bravo"),
            app("Alpha", "alpha"),
        )

        val state = launcherState()

        assertEquals(listOf("Alpha", "Bravo", "Zulu"), state.visibleApps.map(App::label))
    }

    @Test
    fun storedLauncherOrderComesFirstAndAppsNotInItFollowAlphabetically() {
        launchableApps.apps = listOf(
            app("Alpha", "alpha"),
            app("Charlie", "charlie"),
            app("Bravo", "bravo"),
            app("Zulu", "zulu"),
        )
        launcherOrderStore.store(listOf("example.zulu", "example.uninstalled", "example.bravo"))

        val state = launcherState()

        assertEquals(listOf("Zulu", "Bravo", "Alpha", "Charlie"), state.visibleApps.map(App::label))
    }

    @Test
    fun movingAnAppByAPlaceAndARowStoresTheLauncherOrderOnCommit() {
        launchableApps.apps = ('a'..'g').map { letter -> app("App $letter", "$letter") }
        val state = launcherState()
        val appA = state.apps.first()

        state.startMove(appA)
        state.move(1)
        state.move(TileGeometry.COLUMN_COUNT)

        assertEquals("bcdefga".map { letter -> "App $letter" }, state.visibleApps.map(App::label))
        assertEquals(appA, state.movingApp)
        assertEquals(emptyList<String>(), launcherOrderStore.packageNames)

        state.commitMove()

        assertEquals(null, state.movingApp)
        assertEquals("bcdefga".map { letter -> "example.$letter" }, launcherOrderStore.packageNames)
    }

    @Test
    fun committingAMoveThatChangedNothingStoresNoLauncherOrder() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()

        state.startMove(state.apps.first())
        state.move(-1)
        state.commitMove()

        assertEquals(null, state.movingApp)
        assertEquals(emptyList<String>(), launcherOrderStore.packageNames)
    }

    @Test
    fun movedTileStopsAtTheEndsOfTheGrid() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        val state = launcherState()
        state.startMove(state.apps[1])

        state.move(-TileGeometry.COLUMN_COUNT)
        assertEquals(listOf("Bravo", "Alpha", "Charlie"), state.visibleApps.map(App::label))
        state.move(TileGeometry.COLUMN_COUNT)
        assertEquals(listOf("Alpha", "Charlie", "Bravo"), state.visibleApps.map(App::label))
        state.move(1)
        assertEquals(listOf("Alpha", "Charlie", "Bravo"), state.visibleApps.map(App::label))
    }

    @Test
    fun hiddenAppKeepsItsSlotThroughAMoveAndComesBackThere() {
        launchableApps.apps = listOf(
            app("Alpha", "alpha"),
            app("Bravo", "bravo"),
            app("Charlie", "charlie"),
            app("Delta", "delta"),
        )
        val state = launcherState()
        state.setHidden(state.apps[1], hidden = true)

        state.startMove(state.apps.first())
        state.move(1)
        state.commitMove()

        assertEquals(listOf("Charlie", "Alpha", "Delta"), state.visibleApps.map(App::label))
        assertEquals(listOf("example.charlie", "example.bravo", "example.alpha", "example.delta"), launcherOrderStore.packageNames)
        state.setHidden(state.hiddenApps.single(), hidden = false)
        assertEquals(listOf("Charlie", "Bravo", "Alpha", "Delta"), state.visibleApps.map(App::label))
    }

    @Test
    fun cancellingAMoveRestoresThePreviousOrderWithoutStoringIt() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        launcherOrderStore.store(listOf("example.charlie"))
        val state = launcherState()

        state.startMove(state.apps.first())
        state.move(2)
        state.cancelMove()

        assertEquals(null, state.movingApp)
        assertEquals(listOf("Charlie", "Alpha", "Bravo"), state.visibleApps.map(App::label))
        assertEquals(listOf("example.charlie"), launcherOrderStore.packageNames)
    }

    @Test
    fun installedAppJoinsTheEndAndUninstalledAppLeavesTheStoredOrderAtTheNextCommit() {
        launchableApps.apps = listOf(app("Bravo", "bravo"), app("Charlie", "charlie"), app("Delta", "delta"))
        launcherOrderStore.store(listOf("example.delta", "example.charlie", "example.bravo"))
        val state = launcherState()

        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Delta", "delta"))
        packageChangeEvents.emit()

        assertEquals(listOf("Delta", "Bravo", "Alpha"), state.visibleApps.map(App::label))
        state.startMove(state.apps.last())
        state.move(-1)
        state.commitMove()
        assertEquals(listOf("example.delta", "example.alpha", "example.bravo"), launcherOrderStore.packageNames)
    }

    @Test
    fun uninstallingTheMovedAppEndsTheMove() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        val state = launcherState()
        state.startMove(state.apps.first())
        state.move(1)

        launchableApps.apps = listOf(app("Bravo", "bravo"), app("Charlie", "charlie"))
        packageChangeEvents.emit()
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        packageChangeEvents.emit()

        assertEquals(null, state.movingApp)
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), state.visibleApps.map(App::label))
    }

    @Test
    fun packageChangeLoadsAgainFromTheCurrentCatalog() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()
        val catalog = state.apps

        packageChangeEvents.emit()

        assertEquals(listOf(emptyList(), catalog), launchableApps.knownCatalogs)
    }

    @Test
    fun removedAppIsNoLongerKnownToTheNextLoad() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launcherState()

        launchableApps.apps = listOf(app("Alpha", "alpha"))
        packageChangeEvents.emit()
        packageChangeEvents.emit()

        assertEquals(listOf("Alpha"), launchableApps.knownCatalogs.last().map(App::label))
    }

    @Test
    fun hidingAndShowingAnAppMovesItBetweenVisibleAndHiddenApps() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()
        val alpha = state.apps.first()

        state.setHidden(alpha, hidden = true)

        assertEquals(listOf("Bravo"), state.visibleApps.map(App::label))
        assertEquals(listOf("Alpha"), state.hiddenApps.map(App::label))
        assertEquals(setOf("example.alpha"), appVisibilityStore.hiddenPackageNames)

        state.setHidden(alpha, hidden = false)

        assertEquals(listOf("Alpha", "Bravo"), state.visibleApps.map(App::label))
        assertEquals(emptyList<App>(), state.hiddenApps)
    }

    @Test
    fun hiddenAppStaysHiddenAfterUninstallAndReinstall() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()
        state.setHidden(state.apps.first(), hidden = true)

        launchableApps.apps = listOf(app("Bravo", "bravo"))
        packageChangeEvents.emit()

        assertEquals(listOf("Bravo"), state.apps.map(App::label))
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        packageChangeEvents.emit()

        assertEquals(listOf("Bravo"), state.visibleApps.map(App::label))
        assertEquals(listOf("Alpha"), state.hiddenApps.map(App::label))
    }

    @Test
    fun hiddenAppsAreReadFromTheVisibilityStore() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        appVisibilityStore.setHidden("example.bravo", hidden = true)

        val state = launcherState()

        assertEquals(listOf("Alpha"), state.visibleApps.map(App::label))
        assertEquals(listOf("Bravo"), state.hiddenApps.map(App::label))
    }

    @Test
    fun launchingAnAppOpensItWithoutMessage() {
        launchableApps.apps = listOf(app("Alpha", "alpha"))
        val state = launcherState()

        state.launch(state.apps.single())

        assertEquals(listOf("Alpha"), appLauncher.launchedApps.map(App::label))
        assertEquals(null, state.message)
    }

    @Test
    fun launchFailureShowsAMessageAndRefreshesTheCatalog() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()
        val bravo = state.apps.last()
        appLauncher.succeeds = false
        launchableApps.apps = listOf(app("Alpha", "alpha"))

        state.launch(bravo)

        assertEquals(LauncherMessage.LaunchFailure("Bravo"), state.message)
        assertEquals(listOf("Alpha"), state.apps.map(App::label))
    }

    @Test
    fun messageDisappearsAfterFourSeconds() {
        launchableApps.apps = listOf(app("Alpha", "alpha"))
        val state = launcherState()
        appLauncher.succeeds = false
        state.launch(state.apps.single())

        idleMainLooper(3_999)

        assertEquals(LauncherMessage.LaunchFailure("Alpha"), state.message)

        idleMainLooper(1)

        assertEquals(null, state.message)
    }

    @Test
    fun repeatedMessageKeepsItsInitialFourSeconds() {
        launchableApps.apps = listOf(app("Alpha", "alpha"))
        val state = launcherState()
        appLauncher.succeeds = false
        state.launch(state.apps.single())
        idleMainLooper(3_000)

        state.launch(state.apps.single())
        idleMainLooper(1_000)

        assertEquals(null, state.message)
    }

    @Test
    fun differentMessageGetsItsOwnFourSeconds() {
        launchableApps.apps = listOf(app("Alpha", "alpha"))
        val state = launcherState()
        appLauncher.succeeds = false
        state.launch(state.apps.single())
        idleMainLooper(3_000)

        state.chooseWallpaperImage { throw ActivityNotFoundException() }
        idleMainLooper(3_000)

        assertEquals(LauncherMessage.WallpaperImportFailure, state.message)
        idleMainLooper(1_000)
        assertEquals(null, state.message)
    }

    @Test
    fun solidWallpaperIsShownBeforeAnyBackgroundRead() {
        SharedPreferencesWallpaperStore(context).select(Wallpaper.ForestGreen)

        val state = launcherState(
            wallpaperStore = SharedPreferencesWallpaperStore(context),
            ioDispatcher = NeverRunningDispatcher,
        )

        assertEquals(WallpaperSelection.Solid(Wallpaper.ForestGreen), state.wallpaper)
    }

    @Test
    fun imageDecodedDuringThisProcessIsShownBeforeAnyBackgroundRead() {
        val imported = storeImage(Color.RED)

        val state = launcherState(ioDispatcher = NeverRunningDispatcher)

        assertSame(imported.bitmap, (state.wallpaper as WallpaperSelection.Image).bitmap)
    }

    @Test
    fun storedImageIsDecodedOffTheMainThread() {
        storeImage(Color.RED)
        val restoredStore = SharedPreferencesWallpaperStore(context)
        val readThreads = CopyOnWriteArrayList<Thread>()
        val state = launcherState(
            wallpaperStore = object : WallpaperStore by restoredStore {
                override val selection: WallpaperSelection
                    get() = restoredStore.selection.also { readThreads += Thread.currentThread() }
            },
            ioDispatcher = backgroundDispatcher,
        )

        assertEquals(null, state.wallpaper)

        waitUntil { state.wallpaper != null }

        assertColorNear(Color.RED, (state.wallpaper as WallpaperSelection.Image).bitmap.getPixel(0, 0))
        assertNotEquals(Looper.getMainLooper().thread, readThreads.single())
    }

    @Test
    fun selectingAWallpaperAppliesAndStoresIt() {
        val state = launcherState()

        state.selectWallpaper(Wallpaper.InkBlue)

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.wallpaper)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun previewedWallpaperIsDisplayedWithoutBeingSelected() {
        val state = launcherState()

        state.previewWallpaper(WallpaperSelection.Solid(Wallpaper.InkBlue))

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.displayedWallpaper)
        assertEquals(WallpaperSelection.Solid(Wallpaper.Charcoal), state.wallpaper)
        assertEquals(WallpaperSelection.Solid(Wallpaper.Charcoal), SharedPreferencesWallpaperStore(context).selection)

        state.previewWallpaper(null)

        assertEquals(WallpaperSelection.Solid(Wallpaper.Charcoal), state.displayedWallpaper)
    }

    @Test
    fun importedImageCanBeSelectedAgainAfterASolidWallpaper() {
        storeImage(Color.RED)
        val state = launcherState(wallpaperStore = SharedPreferencesWallpaperStore(context))
        state.selectWallpaper(Wallpaper.ForestGreen)

        state.loadImportedImage()
        val image = checkNotNull(state.importedImage)
        assertColorNear(Color.RED, image.bitmap.getPixel(0, 0))
        state.selectImportedImage()

        assertSame(image, state.wallpaper)
        assertSame(image, state.displayedWallpaper)
        val stored = SharedPreferencesWallpaperStore(context).selection as WallpaperSelection.Image
        assertColorNear(Color.RED, stored.bitmap.getPixel(0, 0))
    }

    @Test
    fun importingAnImageMakesItTheImportedImage() {
        val state = launcherState()
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))

        state.importWallpaperImage(document.uri, width = 1920, height = 1080)

        assertSame(state.wallpaper, state.importedImage)
    }

    @Test
    fun importingAnImageAppliesItBoundedToTheRequestedSize() {
        val image = solidImage(3840, 2160, Color.RED)
        val document = registerTestImage(context, "content://example/wallpaper", image)
        val state = launcherState()

        state.importWallpaperImage(document.uri, width = 1920, height = 1080)

        val wallpaper = state.wallpaper as WallpaperSelection.Image
        assertEquals(1920, wallpaper.bitmap.width)
        assertEquals(1080, wallpaper.bitmap.height)
        assertEquals(Color.RED, wallpaper.bitmap.getPixel(960, 540))
        assertEquals(null, state.message)
    }

    @Test
    fun solidWallpaperSelectedDuringAnImageImportStaysApplied() {
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        val state = launcherState()
        document.onOpen = { state.selectWallpaper(Wallpaper.InkBlue) }

        state.importWallpaperImage(document.uri, width = 1920, height = 1080)

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.wallpaper)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun solidWallpaperSelectedBeforeAStoredImageIsAppliedStaysApplied() {
        val imageStored = CountDownLatch(1)
        val applyImage = CountDownLatch(1)
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        val state = launcherState(
            wallpaperStore = object : WallpaperStore by wallpaperStore {
                override fun importImage(uri: Uri, width: Int, height: Int) =
                    wallpaperStore.importImage(uri, width, height).also {
                        imageStored.countDown()
                        check(applyImage.await(5, TimeUnit.SECONDS))
                    }
            },
            ioDispatcher = backgroundDispatcher,
        )

        state.importWallpaperImage(document.uri, width = 1920, height = 1080)
        check(imageStored.await(5, TimeUnit.SECONDS))
        state.selectWallpaper(Wallpaper.InkBlue)
        applyImage.countDown()
        (backgroundDispatcher.executor as ExecutorService).submit {}.get(5, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.wallpaper)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun imageImportCompletingAfterTheActivityIsRecreatedIsShown() {
        val imports = importBlockedInStore()
        val previousScope = CoroutineScope(Job() + Dispatchers.Main.immediate)
        val previousState = launcherState(
            ioDispatcher = backgroundDispatcher,
            scope = previousScope,
        )
        previousState.importWallpaperImage(imports.document.uri, width = 1920, height = 1080)
        check(imports.started.await(5, TimeUnit.SECONDS))
        previousScope.cancel()
        val state = launcherState()

        imports.finish()

        assertColorNear(Color.RED, (state.wallpaper as WallpaperSelection.Image).bitmap.getPixel(0, 0))
    }

    @Test
    fun solidWallpaperSelectedAfterTheActivityIsRecreatedWinsOverTheEarlierImport() {
        val imports = importBlockedInStore()
        val previousScope = CoroutineScope(Job() + Dispatchers.Main.immediate)
        val previousState = launcherState(
            ioDispatcher = backgroundDispatcher,
            scope = previousScope,
        )
        previousState.importWallpaperImage(imports.document.uri, width = 1920, height = 1080)
        check(imports.started.await(5, TimeUnit.SECONDS))
        previousScope.cancel()
        val state = launcherState()
        state.selectWallpaper(Wallpaper.InkBlue)

        imports.finish()

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.wallpaper)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun changeOfTheStoreSupersedesTheStoredImageStillBeingDecoded() {
        storeImage(Color.RED)
        val restoredStore = SharedPreferencesWallpaperStore(context)
        val decoded = CountDownLatch(1)
        val showDecoded = CountDownLatch(1)
        val state = launcherState(
            wallpaperStore = object : WallpaperStore by restoredStore {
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

        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.wallpaper)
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
        launcherState(wallpaperStore = watchedStore, scope = stateScope)
        assertEquals(1, watchers.size)

        stateScope.cancel()

        assertEquals(0, watchers.size)
    }

    @Test
    fun failedImageImportShowsAMessageAndKeepsThePreviousWallpaper() {
        wallpaperStore.select(Wallpaper.InkBlue)
        val document = registerInvalidImage(context, "content://example/invalid")
        val state = launcherState()

        state.importWallpaperImage(document.uri, width = 1920, height = 1080)

        assertEquals(LauncherMessage.WallpaperImportFailure, state.message)
        assertEquals(WallpaperSelection.Solid(Wallpaper.InkBlue), state.wallpaper)
    }

    @Test
    fun unavailableImagePickerShowsTheImportFailureMessage() {
        val state = launcherState()

        state.chooseWallpaperImage { throw ActivityNotFoundException() }

        assertEquals(LauncherMessage.WallpaperImportFailure, state.message)
    }

    @Test
    fun availableImagePickerIsOpenedWithoutMessage() {
        val state = launcherState()
        var pickerOpenings = 0

        state.chooseWallpaperImage { pickerOpenings++ }

        assertEquals(1, pickerOpenings)
        assertEquals(null, state.message)
    }

    private fun storeImage(color: Int): WallpaperSelection.Image {
        val document = registerTestImage(context, "content://example/stored", solidImage(4, 4, color))
        return checkNotNull(wallpaperStore.importImage(document.uri, width = 1920, height = 1080))
    }

    /** An import that stays in the store, once under way, until [BlockedImport.finish]. */
    private fun importBlockedInStore(): BlockedImport {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))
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

    private fun idleMainLooper(milliseconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds))
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "Condition not met" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    private fun launcherState(
        wallpaperStore: WallpaperStore = this.wallpaperStore,
        ioDispatcher: CoroutineDispatcher = Dispatchers.Unconfined,
        scope: CoroutineScope = this.scope,
    ) = LauncherState(
        dependencies = LauncherDependencies(
            launchableApps = launchableApps,
            appLauncher = appLauncher,
            appVisibilityStore = appVisibilityStore,
            launcherOrderStore = launcherOrderStore,
            packageChangeEvents = packageChangeEvents,
            defaultHome = DefaultHome(FakeDefaultHomeAdapter()),
            wallpaperStore = wallpaperStore,
            ioDispatcher = ioDispatcher,
        ),
        scope = scope,
    ).also { state -> state.watchCatalog() }

    private fun app(label: String, packageSuffix: String): App {
        val packageName = "example.$packageSuffix"
        return App(
            componentName = ComponentName(packageName, "$packageName.TvActivity"),
            label = label,
            icon = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
        )
    }

    /** Never runs background work, so that a test sees only what is known on the first frame. */
    private object NeverRunningDispatcher : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) = Unit
    }
}
