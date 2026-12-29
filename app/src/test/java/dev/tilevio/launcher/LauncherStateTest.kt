package dev.tilevio.launcher

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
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
    private val appVisibilityStore = FakeAppVisibilityStore()
    private val launcherOrderStore = FakeLauncherOrderStore()
    private val packageChangeEvents = FakePackageChangeEvents()
    private val context: Context = ApplicationProvider.getApplicationContext()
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

        state.openTvSettings { throw ActivityNotFoundException() }
        idleMainLooper(3_000)

        assertEquals(LauncherMessage.TvSettingsFailure, state.message)
        idleMainLooper(1_000)
        assertEquals(null, state.message)
    }

    private fun idleMainLooper(milliseconds: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds))
    }

    private fun launcherState() = LauncherState(
        dependencies = LauncherDependencies(
            launchableApps = launchableApps,
            appLauncher = appLauncher,
            appVisibilityStore = appVisibilityStore,
            launcherOrderStore = launcherOrderStore,
            packageChangeEvents = packageChangeEvents,
            defaultHome = DefaultHome(FakeDefaultHomeAdapter()),
            wallpaperStore = SharedPreferencesWallpaperStore(context),
            ioDispatcher = Dispatchers.Unconfined,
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
}
