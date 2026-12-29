package dev.tilevio.launcher

import android.content.ComponentName
import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FocusMemoryTest {
    private val alpha = app("alpha")
    private val bravo = app("bravo")
    private val charlie = app("charlie")
    private val delta = app("delta")
    private val apps = listOf(alpha, bravo, charlie, delta)
    private val memory = FocusMemory()

    @Test
    fun theFirstTileGetsTheFocusBeforeAnyTileHadIt() {
        memory.onLauncherOrder(apps)

        assertEquals(alpha, memory.target(apps))
    }

    @Test
    fun theLastFocusedTileGetsTheFocusBackWhereverItIs() {
        memory.onTileFocused(bravo, apps)
        val moved = listOf(alpha, charlie, delta, bravo)
        memory.onLauncherOrder(moved)

        assertEquals(bravo, memory.target(moved))
    }

    @Test
    fun theTileAfterAHiddenAppGetsTheFocus() {
        memory.onTileFocused(bravo, apps)

        assertEquals(charlie, memory.target(listOf(alpha, charlie, delta)))
    }

    @Test
    fun theTileBeforeAHiddenAppGetsTheFocusWhenNoneFollows() {
        memory.onTileFocused(delta, apps)

        assertEquals(bravo, memory.target(listOf(alpha, bravo)))
    }

    @Test
    fun theTileAfterTheNewPlaceOfAMovedAppGetsTheFocusOnceItIsHidden() {
        memory.onTileFocused(alpha, apps)
        memory.onLauncherOrder(listOf(bravo, charlie, alpha, delta))

        assertEquals(delta, memory.target(listOf(bravo, charlie, delta)))
    }

    @Test
    fun hidingEarlierAppsTooDoesNotShiftTheTarget() {
        memory.onTileFocused(charlie, apps)

        assertEquals(delta, memory.target(listOf(delta)))
        assertEquals(bravo, memory.target(listOf(bravo)))
        assertEquals(delta, memory.target(listOf(bravo, delta)))
    }

    @Test
    fun theTileAfterTheLastPlaceOfAnUninstalledAppGetsTheFocus() {
        memory.onTileFocused(alpha, apps)
        memory.onLauncherOrder(listOf(bravo, alpha, charlie, delta))
        val remaining = listOf(bravo, charlie, delta)
        memory.onLauncherOrder(remaining)

        assertEquals(charlie, memory.target(remaining))
    }

    @Test
    fun anAppInstalledWhileAnotherIsRemovedKeepsItsPlaceOnceFocused() {
        memory.onTileFocused(alpha, listOf(alpha, bravo))
        val replaced = listOf(bravo, charlie, delta)
        memory.onLauncherOrder(replaced)
        memory.onTileFocused(charlie, replaced)
        val remaining = listOf(bravo, delta)
        memory.onLauncherOrder(remaining)

        assertEquals(delta, memory.target(remaining))
    }

    @Test
    fun anAppWhoseUpdateChangesItsActivityGetsTheFocusBack() {
        memory.onTileFocused(bravo, apps)
        val updatedBravo = bravo.copy(componentName = ComponentName("example.bravo", "example.bravo.NewActivity"))
        val updated = listOf(alpha, updatedBravo, charlie, delta)
        memory.onLauncherOrder(updated)

        assertEquals(updatedBravo, memory.target(updated))
    }

    @Test
    fun theGearGetsTheFocusUntilATileGainsIt() {
        memory.onTileFocused(bravo, apps)
        memory.preferGear()

        assertEquals(null, memory.target(apps))
        assertEquals(bravo, memory.nearestTile(apps))

        memory.onTileFocused(charlie, apps)

        assertEquals(charlie, memory.target(apps))
    }

    @Test
    fun theTileNearestToAHiddenAppIsReachedFromTheGear() {
        memory.onTileFocused(bravo, apps)
        memory.preferGear()

        val withoutBravo = listOf(alpha, charlie, delta)
        assertEquals(null, memory.target(withoutBravo))
        assertEquals(charlie, memory.nearestTile(withoutBravo))
        assertEquals(alpha, memory.nearestTile(listOf(alpha)))
        assertEquals(bravo, memory.nearestTile(apps))
    }

    @Test
    fun theGearGetsTheFocusWhenNoTileIsVisible() {
        memory.onTileFocused(bravo, apps)

        assertEquals(null, memory.target(emptyList()))
    }

    private fun app(name: String) = App(
        componentName = ComponentName("example.$name", "example.$name.TvActivity"),
        label = name,
        icon = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
    )
}
