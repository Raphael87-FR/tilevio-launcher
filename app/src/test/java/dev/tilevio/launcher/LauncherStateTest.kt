package dev.tilevio.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.geometry.Rect
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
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
    private val inputSource = FakeInputSource()
    private val appVisibilityStore = FakeAppVisibilityStore()
    private val launcherOrderStore = FakeLauncherOrderStore()
    private val packageChangeEvents = FakePackageChangeEvents()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val anchor = Rect(0f, 0f, 160f, 90f)
    private val scope = CoroutineScope(Job() + Dispatchers.Main.immediate)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun catalogIsPresentedAlphabetically() {
        launchableApps.apps = listOf(
            app("Zulu", "zulu"),
            app("Bravo", "bravo"),
            app("Alpha", "alpha"),
        )

        val state = launcherState()

        assertEquals(listOf("Alpha", "Bravo", "Zulu"), state.visibleTiles.map(Tile::label))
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

        assertEquals(listOf("Zulu", "Bravo", "Alpha", "Charlie"), state.visibleTiles.map(Tile::label))
    }

    @Test
    fun movingAnAppByAPlaceAndARowStoresTheLauncherOrderOnCommit() {
        launchableApps.apps = ('a'..'g').map { letter -> app("App $letter", "$letter") }
        val state = launcherState()
        val appA = state.apps.first()

        state.startMoveOf(appA)
        state.move(1)
        state.move(TileGeometry.COLUMN_COUNT)

        assertEquals("bcdefga".map { letter -> "App $letter" }, state.visibleTiles.map(Tile::label))
        assertEquals(appA.key, (state.mode as LauncherMode.Move).tileKey)
        assertEquals(emptyList<String>(), launcherOrderStore.tileIds)

        state.commitMove()

        assertEquals(LauncherMode.Tiles, state.mode)
        assertEquals("bcdefga".map { letter -> "example.$letter" }, launcherOrderStore.tileIds)
    }

    @Test
    fun committingAMoveThatChangedNothingStoresNoLauncherOrder() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()

        state.startMoveOf(state.apps.first())
        state.move(-1)
        state.commitMove()

        assertEquals(LauncherMode.Tiles, state.mode)
        assertEquals(emptyList<String>(), launcherOrderStore.tileIds)
    }

    @Test
    fun movedTileStopsAtTheEndsOfTheGrid() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        val state = launcherState()
        state.startMoveOf(state.apps[1])

        state.move(-TileGeometry.COLUMN_COUNT)
        assertEquals(listOf("Bravo", "Alpha", "Charlie"), state.visibleTiles.map(Tile::label))
        state.move(TileGeometry.COLUMN_COUNT)
        assertEquals(listOf("Alpha", "Charlie", "Bravo"), state.visibleTiles.map(Tile::label))
        state.move(1)
        assertEquals(listOf("Alpha", "Charlie", "Bravo"), state.visibleTiles.map(Tile::label))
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

        state.startMoveOf(state.apps.first())
        state.move(1)
        state.commitMove()

        assertEquals(listOf("Charlie", "Alpha", "Delta"), state.visibleTiles.map(Tile::label))
        assertEquals(listOf("example.charlie", "example.bravo", "example.alpha", "example.delta"), launcherOrderStore.tileIds)
        state.setHidden(state.hiddenApps.single(), hidden = false)
        assertEquals(listOf("Charlie", "Bravo", "Alpha", "Delta"), state.visibleTiles.map(Tile::label))
    }

    @Test
    fun cancellingAMoveRestoresThePreviousOrderWithoutStoringIt() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        launcherOrderStore.store(listOf("example.charlie"))
        val state = launcherState()

        state.startMoveOf(state.apps.first())
        state.move(2)
        state.back()

        assertEquals(LauncherMode.Tiles, state.mode)
        assertEquals(listOf("Charlie", "Alpha", "Bravo"), state.visibleTiles.map(Tile::label))
        assertEquals(listOf("example.charlie"), launcherOrderStore.tileIds)
    }

    @Test
    fun installedAppJoinsTheEndAndUninstalledAppLeavesTheStoredOrderAtTheNextCommit() {
        launchableApps.apps = listOf(app("Bravo", "bravo"), app("Charlie", "charlie"), app("Delta", "delta"))
        launcherOrderStore.store(listOf("example.delta", "example.charlie", "example.bravo"))
        val state = launcherState()

        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Delta", "delta"))
        packageChangeEvents.emit()

        assertEquals(listOf("Delta", "Bravo", "Alpha"), state.visibleTiles.map(Tile::label))
        state.startMoveOf(state.apps.last())
        state.move(-1)
        state.commitMove()
        assertEquals(listOf("example.delta", "example.alpha", "example.bravo"), launcherOrderStore.tileIds)
    }

    @Test
    fun anAppCanBeMovedAmongTheInputsWhichOtherwiseFollowTheAppsInTheirOwnOrder() {
        launchableApps.apps = listOf(app("Zulu", "zulu"), app("Alpha", "alpha"))
        inputSource.inputs = listOf(Input("tv/.Hdmi/HW2", "Xbox"), Input("tv/.Hdmi/HW3", "Decoder"))
        val state = launcherState()
        assertEquals(listOf("Alpha", "Zulu", "Xbox", "Decoder"), state.visibleTiles.map(Tile::label))

        state.startMoveOf(state.apps.last())
        state.move(1)
        state.commitMove()

        assertEquals(listOf("Alpha", "Xbox", "Zulu", "Decoder"), state.visibleTiles.map(Tile::label))
        assertEquals(listOf("example.alpha", "tv/.Hdmi/HW2", "example.zulu", "tv/.Hdmi/HW3"), launcherOrderStore.tileIds)
    }

    @Test
    fun inputsAreNoLongerWatchedOnceTheCatalogIsNot() {
        val state = launcherState(watch = false)
        val stopWatching = state.watchCatalog()

        stopWatching()
        inputSource.inputs = listOf(Input("tv/.Hdmi/HW2", "Xbox"))
        inputSource.emit()

        assertEquals(emptyList<Tile>(), state.tiles)
    }

    @Test
    fun uninstallingTheMovedAppEndsTheMove() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        val state = launcherState()
        state.startMoveOf(state.apps.first())
        state.move(1)

        launchableApps.apps = listOf(app("Bravo", "bravo"), app("Charlie", "charlie"))
        packageChangeEvents.emit()
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        packageChangeEvents.emit()

        assertEquals(LauncherMode.Tiles, state.mode)
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), state.visibleTiles.map(Tile::label))
    }

    @Test
    fun settingsOpensOnItsMainLevelFromTheTilesOnly() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()
        val alpha = state.apps.first()

        state.openTileMenu(alpha, anchor)
        state.openSettings()
        assertEquals(LauncherMode.TileMenu(alpha.key, anchor), state.mode)

        state.startMove()
        val move = state.mode
        state.openSettings()
        assertEquals(LauncherMode.Move(alpha.key, emptyList()), move)
        assertEquals(move, state.mode)

        state.commitMove()
        state.openSettings()
        assertEquals(LauncherMode.Settings(SettingsLevel.Main), state.mode)
    }

    @Test
    fun tileMenuOpensFromTheTilesOnly() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()
        val (alpha, bravo) = state.apps

        state.openSettings()
        state.openTileMenu(alpha, anchor)
        assertEquals(LauncherMode.Settings(SettingsLevel.Main), state.mode)

        state.home()
        state.startMoveOf(alpha)
        state.openTileMenu(bravo, anchor)
        assertEquals(alpha.key, (state.mode as LauncherMode.Move).tileKey)
    }

    @Test
    fun tileMenuDoesNotOpenForAnAppThatWentAway() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()
        val alpha = state.apps.first()
        launchableApps.apps = listOf(app("Bravo", "bravo"))
        packageChangeEvents.emit()

        state.openTileMenu(alpha, anchor)

        assertEquals(LauncherMode.Tiles, state.mode)
    }

    @Test
    fun theTileMenuActionsDoNothingWithoutIt() {
        launchableApps.apps = listOf(app("Alpha", "alpha"))
        val state = launcherState()

        state.startMove()
        state.hide()
        state.openInfo { error("No Tile Menu, so no page to open") }
        state.openSettingsLevel(SettingsLevel.Apps)

        assertEquals(LauncherMode.Tiles, state.mode)
        assertEquals(emptyList<App>(), state.hiddenApps)
    }

    @Test
    fun hidingFromTheTileMenuClosesItAndSaysSo() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()
        state.openTileMenu(state.apps.first(), anchor)

        state.hide()

        assertEquals(LauncherMode.Tiles, state.mode)
        assertEquals(listOf("Bravo"), state.visibleTiles.map(Tile::label))
        assertEquals(LauncherMessage.AppHidden("Alpha"), state.message)
    }

    @Test
    fun backLeavesADeeperSettingsLevelForTheMainOneThenForTheTiles() {
        val state = launcherState()
        state.openSettings()
        state.openSettingsLevel(SettingsLevel.Apps)
        assertEquals(LauncherMode.Settings(SettingsLevel.Apps), state.mode)

        state.back()
        assertEquals(
            LauncherMode.Settings(SettingsLevel.Main, returnedFrom = SettingsLevel.Apps),
            state.mode,
        )
        state.back()
        assertEquals(LauncherMode.Tiles, state.mode)
        state.back()
        assertEquals(LauncherMode.Tiles, state.mode)

        state.openSettings()
        assertEquals(LauncherMode.Settings(SettingsLevel.Main), state.mode)
    }

    @Test
    fun backClosesTheTileMenu() {
        launchableApps.apps = listOf(app("Alpha", "alpha"))
        val state = launcherState()
        state.openTileMenu(state.apps.first(), anchor)

        state.back()

        assertEquals(LauncherMode.Tiles, state.mode)
    }

    @Test
    fun backLeavesTheColorLevelForTheWallpaperOne() {
        val state = launcherState()
        state.openSettings()
        state.openSettingsLevel(SettingsLevel.Wallpaper)
        state.openSettingsLevel(SettingsLevel.Color)

        state.back()
        assertEquals(
            LauncherMode.Settings(SettingsLevel.Wallpaper, returnedFrom = SettingsLevel.Color),
            state.mode,
        )

        state.back()
        assertEquals(
            LauncherMode.Settings(SettingsLevel.Main, returnedFrom = SettingsLevel.Wallpaper),
            state.mode,
        )
    }

    @Test
    fun homeGoesBackToTheTilesFromAnyMode() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        val state = launcherState()

        state.openTileMenu(state.apps.first(), anchor)
        state.home()
        assertEquals(LauncherMode.Tiles, state.mode)

        state.openSettings()
        state.openSettingsLevel(SettingsLevel.Wallpaper)
        state.home()
        assertEquals(LauncherMode.Tiles, state.mode)

        state.openSettings()
        assertEquals(LauncherMode.Settings(SettingsLevel.Main), state.mode)
        state.home()
        assertEquals(LauncherMode.Tiles, state.mode)

        state.startMoveOf(state.apps.first())
        state.move(1)
        state.home()
        assertEquals(LauncherMode.Tiles, state.mode)
        assertEquals(listOf("Alpha", "Bravo"), state.visibleTiles.map(Tile::label))
        assertEquals(emptyList<String>(), launcherOrderStore.tileIds)
    }

    @Test
    fun uninstallingTheAppOfTheTileMenuClosesItForGood() {
        val alpha = app("Alpha", "alpha")
        val bravo = app("Bravo", "bravo")
        launchableApps.apps = listOf(alpha, bravo)
        val state = launcherState()
        state.openTileMenu(alpha, anchor)

        launchableApps.apps = listOf(alpha)
        packageChangeEvents.emit()
        assertEquals(LauncherMode.TileMenu(alpha.key, anchor), state.mode)

        launchableApps.apps = listOf(bravo)
        packageChangeEvents.emit()
        assertEquals(LauncherMode.Tiles, state.mode)
        launchableApps.apps = listOf(alpha, bravo)
        packageChangeEvents.emit()
        assertEquals(LauncherMode.Tiles, state.mode)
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

        assertEquals(listOf("Bravo"), state.visibleTiles.map(Tile::label))
        assertEquals(listOf("Alpha"), state.hiddenApps.map(App::label))
        assertEquals(setOf("example.alpha"), appVisibilityStore.hiddenPackageNames)

        state.setHidden(alpha, hidden = false)

        assertEquals(listOf("Alpha", "Bravo"), state.visibleTiles.map(Tile::label))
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

        assertEquals(listOf("Bravo"), state.visibleTiles.map(Tile::label))
        assertEquals(listOf("Alpha"), state.hiddenApps.map(App::label))
    }

    @Test
    fun hiddenAppsAreReadFromTheVisibilityStore() {
        launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        appVisibilityStore.setHidden("example.bravo", hidden = true)

        val state = launcherState()

        assertEquals(listOf("Alpha"), state.visibleTiles.map(Tile::label))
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

        state.open(LauncherMessage.TvSettingsFailure) { throw ActivityNotFoundException() }
        idleMainLooper(3_000)

        assertEquals(LauncherMessage.TvSettingsFailure, state.message)
        idleMainLooper(1_000)
        assertEquals(null, state.message)
    }

    @Test
    fun openingAnExternalActivityShowsTheRefusalOnlyWhenAndroidRefuses() {
        val state = launcherState()
        var openings = 0

        state.open(LauncherMessage.ImagePickerFailure) { openings++ }

        assertEquals(1, openings)
        assertEquals(null, state.message)

        state.open(LauncherMessage.ImagePickerFailure) { throw ActivityNotFoundException() }
        assertEquals(LauncherMessage.ImagePickerFailure, state.message)

        state.open(LauncherMessage.DefaultHomeFailure) { throw SecurityException() }
        assertEquals(LauncherMessage.DefaultHomeFailure, state.message)
    }

    /** Opens the Tile Menu of [app] and chooses Move. */
    private fun LauncherState.startMoveOf(app: App) {
        openTileMenu(app, anchor)
        startMove()
    }

    private fun idleMainLooper(milliseconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds))
    }

    private fun launcherState(watch: Boolean = true) = LauncherState(
        dependencies = LauncherDependencies(
            launchableApps = launchableApps,
            appLauncher = appLauncher,
            inputSource = inputSource,
            appVisibilityStore = appVisibilityStore,
            launcherOrderStore = launcherOrderStore,
            packageChangeEvents = packageChangeEvents,
            defaultHome = DefaultHome(FakeDefaultHomeAdapter()),
            wallpaperStore = SharedPreferencesWallpaperStore(context),
            ioDispatcher = Dispatchers.Unconfined,
        ),
        scope = scope,
    ).also { state -> if (watch) state.watchCatalog() }

    private fun app(label: String, packageSuffix: String): App {
        val packageName = "example.$packageSuffix"
        return App(
            componentName = ComponentName(packageName, "$packageName.TvActivity"),
            label = label,
            icon = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
        )
    }
}
