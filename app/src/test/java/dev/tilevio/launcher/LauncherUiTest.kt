@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package dev.tilevio.launcher

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Duration
import java.util.Calendar
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(
    application = TestTilevioApplication::class,
    sdk = [35],
    instrumentedPackages = ["dev.tilevio.launcher"],
    qualifiers = "w960dp-h540dp",
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherUiTest {
    private companion object {
        const val MOVE_HINT = "Arrows to move, OK to confirm, Back to cancel"
        const val DARK_FOREGROUND = 0xFF171717.toInt()
        val black = WallpaperSelection.Solid(hue = 0, saturation = 0, lightness = 0)

        /** White, yellow and a mid-tone. */
        val lightColors = listOf(
            WallpaperSelection.Solid(hue = 0, saturation = 0, lightness = 100),
            WallpaperSelection.Solid(hue = 60, saturation = 100, lightness = 50),
            WallpaperSelection.Solid(hue = 0, saturation = 0, lightness = 50),
        )
        val hdmi3 = Input(id = "com.example.tv/.HdmiInputService/HW4", label = "HDMI 3")
        val console = Input(id = "com.example.tv/.HdmiInputService/HW5", label = "PlayStation 5")
        const val ALL_APPS_HIDDEN = "All Apps are hidden. Open Settings to show an App again."
        const val EMPTY_CATALOG = "No apps available to open. Install an app and return to Tilevio."
    }

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private lateinit var testApplication: TestTilevioApplication

    @Before
    fun setUp() {
        testApplication = ApplicationProvider.getApplicationContext()
        testApplication.reset()
    }

    @Test
    @Config(qualifiers = "+en")
    fun clockUsesSystemTimeFormat() {
        launchLauncherAt(hour = 13, minute = 37, second = 42)

        composeRule.onNodeWithText("13:37").assertIsDisplayed()

        Settings.System.putInt(testApplication.contentResolver, Settings.System.TIME_12_24, 12)
        launchLauncher()

        composeRule.onNodeWithText("1:37 PM").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en", shadows = [NetworkClockOneHourAhead::class])
    fun clockFollowsSystemTimeAfterManualChangeRatherThanNetworkTime() {
        launchLauncherAt(hour = 13, minute = 37, second = 42)

        composeRule.onNodeWithText("13:37").assertIsDisplayed()

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        setSystemTime(hour = 20, minute = 15, second = 0)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("20:15").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun clockRefreshesAtMinuteChangesWhileLauncherIsVisible() {
        launchLauncherAt(hour = 13, minute = 37, second = 50)
        composeRule.onNodeWithText("13:37").assertIsDisplayed()

        advanceTimeBy(5_000)

        composeRule.onNodeWithText("13:37").assertIsDisplayed()
        composeRule.onNodeWithText("13:38").assertDoesNotExist()

        advanceTimeBy(5_000)

        composeRule.onNodeWithText("13:38").assertIsDisplayed()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        advanceTimeBy(60_000)

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("13:39").assertIsDisplayed()
        openSettings()

        advanceTimeBy(60_000)
        composeRule.onNodeWithText("13:40").assertExists()
        pressBack()

        composeRule.onNodeWithText("13:40").assertIsDisplayed()
    }

    @Test
    fun wallpaperLevelListsTheChoicesInOrderAndOpensOnTheCurrentOne() {
        launchLauncher()
        openSettings()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("#1A1A1A"))

        openWallpaperLevel()

        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
        assertDisplayedInOrder("Color", "Import an image…")
        composeRule.onNodeWithText("Color").assertIsFocused().assertIsSelected().assert(hasText("#1A1A1A"))
        composeRule.onNodeWithText("Custom image").assertDoesNotExist()
        composeRule.onNodeWithText("Change image…").assertDoesNotExist()

        storeImageWallpaper(Color.RED)
        launchLauncher()
        openSettings()
        openWallpaperLevel()

        assertDisplayedInOrder("Color", "Custom image", "Change image…")
        composeRule.onNodeWithText("Color").assertIsNotSelected().assert(hasText("#1A1A1A"))
        composeRule.onNodeWithText("Custom image").assertIsFocused().assertIsSelected()
    }

    @Test
    fun focusingAWallpaperPreviewsItAndBackShowsTheSelectedOneAgain() {
        storeSolidWallpaper(Green)
        storeImageWallpaper(Color.RED)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        val imageBehindPanel = wallpaperPixel()

        press(Key.DirectionUp)

        composeRule.onNodeWithText("Color").assertIsFocused().assertIsNotSelected()
        composeRule.onNodeWithText("Custom image").assertIsSelected()
        assertTrue(isDimmedColor(wallpaperPixel(), 0xFF008000.toInt()))
        pressBack()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Custom image"))
        assertEquals(imageBehindPanel, wallpaperPixel())
        pressBack()
        assertEquals(Color.RED, wallpaperPixel())
    }

    @Test
    fun settingsPanelIsTintedWithTheWallpaperOnScreen() {
        storeSolidWallpaper(InkBlue)
        storeImageWallpaper(0xFF1A1A1A.toInt())
        launchLauncher()
        openSettings()
        // Charcoal #1A1A1A with 8% white.
        assertColorNear(0xFF2C2C2C.toInt(), panelPixel())
        openWallpaperLevel()

        press(Key.DirectionUp)

        composeRule.onNodeWithText("Color").assertIsFocused()
        // Ink blue #142139 with 8% white.
        assertColorNear(0xFF273349.toInt(), panelPixel())
        pressBack()
        assertColorNear(0xFF2C2C2C.toInt(), panelPixel())
    }

    @Test
    @Config(qualifiers = "+en")
    fun whatIsDrawnOnTheWallpaperIsWhiteOnADarkOneAndDarkOnALightOne() {
        launchLauncher()
        assertHeaderAndMessageColor(Color.WHITE)

        for (light in listOf(Color.WHITE, Color.YELLOW, 0xFF808080.toInt())) {
            storeImageWallpaper(light)
            launchLauncher()
            assertHeaderAndMessageColor(DARK_FOREGROUND)
        }
        for (light in lightColors) {
            storeSolidWallpaper(light)
            launchLauncher()
            assertHeaderAndMessageColor(DARK_FOREGROUND)
        }

        storeImageWallpaper(Color.BLACK)
        launchLauncher()
        assertHeaderAndMessageColor(Color.WHITE)
        storeSolidWallpaper(black)
        launchLauncher()
        assertHeaderAndMessageColor(Color.WHITE)
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun tileFocusOutlineAndMoveArrowsAreDarkOnALightWallpaper() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha").copy(banner = solidImage(32, 18, Color.RED)))
        storeImageWallpaper(Color.WHITE)
        launchLauncher()
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()

        assertEquals(DARK_FOREGROUND, tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.02f))
        assertEquals(Color.WHITE, tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.04f))

        startMoveFromTheTileMenu()

        val tile = composeRule.onNodeWithContentDescription("Alpha").fetchSemanticsNode().boundsInRoot
        val leftGutter = Rect(tile.left - 20f, tile.top, tile.left - 1f, tile.bottom)
        val rightGutter = Rect(tile.right + 1f, tile.top, tile.right + 20f, tile.bottom)
        assertTrue(DARK_FOREGROUND in pixelsIn(leftGutter))
        assertTrue(DARK_FOREGROUND in pixelsIn(rightGutter))
    }

    @Test
    @Config(qualifiers = "+en")
    fun foregroundFollowsThePreviewedWallpaperThenTheSelectedOneAgain() {
        storeImageWallpaper(Color.WHITE)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        // The scrim dims the Launcher: the message is compared with the Wallpaper around it.
        assertTrue(emptyMessagePixels().minOf(::brightness) < brightness(wallpaperPixel()))

        composeRule.onNodeWithText("Color").requestFocus()
        composeRule.waitForIdle()

        assertTrue(emptyMessagePixels().maxOf(::brightness) > brightness(wallpaperPixel()))
        closeSettingsFromWallpaper()
        assertHeaderAndMessageColor(DARK_FOREGROUND)
    }

    @Test
    @Config(qualifiers = "+en")
    fun foregroundFollowsTheDefaultColorWhileTheWallpaperIsUnknown() {
        storeImageWallpaper(Color.WHITE, store = SharedPreferencesWallpaperStore(testApplication))
        val pendingIo = ArrayDeque<Runnable>()
        testApplication.ioDispatcher = Executor { pendingIo.addLast(it) }.asCoroutineDispatcher()

        launchLauncher()

        assertHeaderAndMessageColor(Color.WHITE)
        composeRule.runOnUiThread {
            while (pendingIo.isNotEmpty()) pendingIo.removeFirst().run()
        }
        composeRule.waitForIdle()
        assertHeaderAndMessageColor(DARK_FOREGROUND)
    }

    @Test
    @Config(qualifiers = "+en")
    fun panelAndTileMenuStayDarkEnoughForTheirTextOnALightWallpaper() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        val lightWallpapers: List<() -> Unit> =
            listOf(Color.WHITE, Color.YELLOW, 0xFF808080.toInt()).map { light -> { storeImageWallpaper(light) } } +
                (lightColors + black).map { color -> { storeSolidWallpaper(color) } }
        for (storeWallpaper in lightWallpapers) {
            storeWallpaper()
            launchLauncher()
            openSettings()
            assertTextIsLegible(panelPixel(), focusedRowPixel("Wallpaper"))
            pressBack()
            composeRule.onNodeWithContentDescription("Alpha").requestFocus()

            longPressOk()

            val menuPadding = composeRule.onNodeWithText("Move").assertIsFocused().fetchSemanticsNode().boundsInRoot
                .let { move -> wallpaperPixel(x = move.center.x.toInt(), y = move.top.toInt() - 4) }
            assertTextIsLegible(menuPadding, focusedRowPixel("Move"))
            pressBack()
        }
    }

    @Test
    fun panelKeepsTheHueOfALightWallpaper() {
        storeImageWallpaper(Color.YELLOW)
        launchLauncher()

        openSettings()

        val panel = panelPixel()
        // Yellow: equal red and green, well above blue.
        assertEquals(Color.red(panel).toFloat(), Color.green(panel).toFloat(), 4f)
        assertTrue(Color.red(panel) > 2 * Color.blue(panel))
    }

    @Test
    fun leavingTheWallpaperLevelDoesNotShowThePreviewForAFrame() {
        storeImageWallpaper(Color.RED)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        val imageBehindPanel = wallpaperPixel()
        press(Key.DirectionUp)
        composeRule.onNodeWithText("Color").assertIsFocused()

        showOneFrameAfter { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        assertEquals(imageBehindPanel, wallpaperPixel())
    }

    @Test
    fun homeClosesTheWallpaperLevelAndShowsTheSelectedWallpaper() {
        storeImageWallpaper(Color.RED)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        press(Key.DirectionUp)
        composeRule.onNodeWithText("Color").assertIsFocused()

        pressHome()

        composeRule.onNodeWithText("Color").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        assertEquals(Color.RED, wallpaperPixel())
        openSettings()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Custom image"))
    }

    @Test
    fun colorLevelOpensOnHueWithTheSavedColor() {
        storeSolidWallpaper(InkBlue)
        launchLauncher()
        openSettings()
        openWallpaperLevel()

        openColorLevel()

        composeRule.onNodeWithText("Hue").assertIsFocused().assert(hasText("218°"))
        composeRule.onNodeWithText("Saturation").assert(hasText("49%"))
        composeRule.onNodeWithText("Lightness").assert(hasText("15%"))
        assertDisplayedInOrder("Wallpaper", "Color", "Hue", "Saturation", "Lightness", "#142139")
        assertTrue(isDimmedColor(wallpaperPixel(), 0xFF142139.toInt()))
    }

    @Test
    fun leftAndRightChangeTheFocusedSliderByOneAndPreviewTheColorWithoutStoringIt() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()
        val charcoalBehindPanel = wallpaperPixel()

        press(Key.DirectionRight)
        composeRule.onNodeWithText("Hue").assertIsFocused().assert(hasText("1°"))
        press(Key.DirectionDown)
        composeRule.onNodeWithText("Saturation").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 2)
        composeRule.onNodeWithText("Lightness").assertIsFocused().assert(hasText("12%"))
        press(Key.DirectionLeft)

        composeRule.onNodeWithText("Lightness").assertIsFocused().assert(hasText("11%"))
        composeRule.onNodeWithText("#1C1C1C").assertIsDisplayed()
        assertTrue(brightness(wallpaperPixel()) > brightness(charcoalBehindPanel))
        // Charcoal #1C1C1C with 8% white.
        assertColorNear(0xFF2E2E2E.toInt(), panelPixel())
        assertEquals(WallpaperSelection.Solid.Default, SharedPreferencesWallpaperStore(testApplication).savedColor)
    }

    @Test
    fun slidersStopAtBothEndsAndKeepTheFocus() {
        storeSolidWallpaper(WallpaperSelection.Solid(hue = 358, saturation = 1, lightness = 99))
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()

        press(Key.DirectionRight, times = 3)
        composeRule.onNodeWithText("Hue").assertIsFocused().assert(hasText("359°"))
        press(Key.DirectionDown)
        press(Key.DirectionLeft, times = 3)
        composeRule.onNodeWithText("Saturation").assertIsFocused().assert(hasText("0%"))
        press(Key.DirectionDown)
        press(Key.DirectionRight, times = 3)
        composeRule.onNodeWithText("Lightness").assertIsFocused().assert(hasText("100%"))
        composeRule.onNodeWithText("#FFFFFF").assertIsDisplayed()
    }

    @Test
    fun holdingAKeyCrossesTheWholeHueRangeInAboutFourSecondsAndPreviewsTheColor() {
        storeSolidWallpaper(WallpaperSelection.Solid(hue = 0, saturation = 100, lightness = 50))
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()

        composeRule.onRoot().performKeyInput {
            keyDown(Key.DirectionRight)
            advanceEventTime(1_500)
        }
        composeRule.waitForIdle()
        val hueAfterFirstPart = hue()
        composeRule.onRoot().performKeyInput { advanceEventTime(1_500) }
        composeRule.waitForIdle()
        val hueAfterSecondPart = hue()
        // The value speeds up, but has not crossed the range after three seconds.
        assertTrue(hueAfterSecondPart - hueAfterFirstPart > 2 * hueAfterFirstPart)
        assertTrue(hueAfterSecondPart < 300)
        val previewed = WallpaperSelection.Solid(hueAfterSecondPart, saturation = 100, lightness = 50)
        composeRule.onNodeWithText(previewed.hexCode).assertIsDisplayed()
        assertTrue(isDimmedColor(wallpaperPixel(), previewed.color.toArgb()))

        composeRule.onRoot().performKeyInput { advanceEventTime(1_500) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Hue").assertIsFocused().assert(hasText("359°"))
        composeRule.onRoot().performKeyInput { keyUp(Key.DirectionRight) }

        press(Key.DirectionLeft)
        composeRule.onNodeWithText("Hue").assertIsFocused().assert(hasText("358°"))

        composeRule.onRoot().performKeyInput {
            keyDown(Key.DirectionLeft)
            advanceEventTime(4_500)
            keyUp(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Hue").assertIsFocused().assert(hasText("0°"))
    }

    @Test
    fun aSinglePressRightAfterAHeldOneInTheSameDirectionChangesTheValueByOne() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()
        composeRule.onRoot().performKeyInput {
            keyDown(Key.DirectionRight)
            advanceEventTime(1_500)
            keyUp(Key.DirectionRight)
        }
        composeRule.waitForIdle()
        val hueAfterHolding = hue()

        press(Key.DirectionRight)

        assertEquals(hueAfterHolding + 1, hue())
    }

    @Test
    fun okOnAnySliderSavesTheWholeColorAndReturnsToColor() {
        // Each color moves every slider by one from the previous one, starting from Charcoal.
        val expected = listOf(
            WallpaperSelection.Solid(hue = 1, saturation = 1, lightness = 11),
            WallpaperSelection.Solid(hue = 2, saturation = 2, lightness = 12),
            WallpaperSelection.Solid(hue = 3, saturation = 3, lightness = 13),
        )
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        for ((color, upPresses) in expected.zip(listOf(0, 1, 2))) {
            openColorLevel()
            press(Key.DirectionRight)
            press(Key.DirectionDown)
            press(Key.DirectionRight)
            press(Key.DirectionDown)
            press(Key.DirectionRight)
            press(Key.DirectionUp, times = upPresses)

            press(Key.DirectionCenter)

            composeRule.onNodeWithText("Color").assertIsFocused().assertIsSelected()
            composeRule.onNodeWithText("Hue").assertDoesNotExist()
            assertEquals(color, SharedPreferencesWallpaperStore(testApplication).selection)
        }
        pressBack()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("#222020"))
        pressBack()
        assertEquals(0xFF222020.toInt(), wallpaperPixel())
    }

    @Test
    fun backDiscardsTheColorWithoutShowingItForAFrame() {
        storeSolidWallpaper(Green)
        for (selectImage in listOf(false, true)) {
            if (selectImage) storeImageWallpaper(Color.RED)
            launchLauncher()
            openSettings()
            openWallpaperLevel()
            composeRule.onNodeWithText("Color").requestFocus()
            composeRule.waitForIdle()
            val savedColorBehindPanel = wallpaperPixel()
            openColorLevel()
            press(Key.DirectionRight, times = 5)
            assertTrue(savedColorBehindPanel != wallpaperPixel())

            showOneFrameAfter { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

            composeRule.onNodeWithText("Hue").assertDoesNotExist()
            assertEquals(savedColorBehindPanel, wallpaperPixel())
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Color").assertIsFocused().assert(hasText("#008000"))
            assertEquals(savedColorBehindPanel, wallpaperPixel())
            assertEquals(Green, SharedPreferencesWallpaperStore(testApplication).savedColor)
        }
        closeSettingsFromWallpaper()
        assertEquals(Color.RED, wallpaperPixel())
    }

    @Test
    fun homeDiscardsTheColorWithoutShowingItForAFrame() {
        storeSolidWallpaper(Green)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()
        press(Key.DirectionRight, times = 5)

        showOneFrameAfter { sendHomeIntent() }

        composeRule.onNodeWithText("Hue").assertDoesNotExist()
        assertEquals(0xFF008000.toInt(), wallpaperPixel())
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        assertEquals(0xFF008000.toInt(), wallpaperPixel())
        assertEquals(Green, SharedPreferencesWallpaperStore(testApplication).savedColor)
    }

    @Test
    fun keyPressedRightAfterHomeDoesNotBringTheDiscardedColorBack() {
        storeSolidWallpaper(Green)
        storeImageWallpaper(Color.RED)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()

        composeRule.runOnUiThread {
            sendHomeIntent()
            // The sliders still have the focus until the next frame.
            for (keyCode in listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)) {
                composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                composeRule.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        assertEquals(Color.RED, wallpaperPixel())
        assertEquals(Green, SharedPreferencesWallpaperStore(testApplication).savedColor)
    }

    @Test
    fun savedGreyKeepsItsHueAfterAnImageAndARestart() {
        storeSolidWallpaper(WallpaperSelection.Solid(hue = 218, saturation = 0, lightness = 50))
        storeImageWallpaper(Color.RED, store = SharedPreferencesWallpaperStore(testApplication))
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        composeRule.onNodeWithText("Color").assert(hasText("#808080"))

        openColorLevel()

        composeRule.onNodeWithText("Hue").assertIsFocused().assert(hasText("218°"))
    }

    @Test
    fun colorSavedDuringAnImageImportWins() {
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        val pendingIo = ArrayDeque<Runnable>()
        testApplication.ioDispatcher = Executor { pendingIo.addLast(it) }.asCoroutineDispatcher()
        launchLauncher()
        openSettings()
        val picker = openImagePicker()
        composeRule.runOnUiThread { while (pendingIo.isNotEmpty()) pendingIo.removeFirst().run() }
        completeImageSelection(picker, document.uri)
        openColorLevel()
        // The import is under way in the store when the color is saved.
        document.onOpen = {
            document.onOpen = {}
            press(Key.DirectionCenter)
        }
        press(Key.DirectionDown)
        press(Key.DirectionRight)

        while (pendingIo.isNotEmpty()) pendingIo.removeFirst().run()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Color").assertIsFocused().assertIsSelected()
        composeRule.onNodeWithText("Custom image").assertDoesNotExist()
        assertEquals(
            WallpaperSelection.Solid(hue = 0, saturation = 1, lightness = 10),
            SharedPreferencesWallpaperStore(testApplication).selection,
        )
    }

    @Test
    fun slidersExposeTheirNameValueAndRangeAndCanBeSetByAccessibilityServices() {
        storeSolidWallpaper(InkBlue)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()
        for ((name, range) in listOf(
            "Hue" to ProgressBarRangeInfo(218f, 0f..359f, steps = 358),
            "Saturation" to ProgressBarRangeInfo(49f, 0f..100f, steps = 99),
            "Lightness" to ProgressBarRangeInfo(15f, 0f..100f, steps = 99),
        )) {
            assertEquals(
                name,
                range,
                composeRule.onNodeWithText(name).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo],
            )
        }
        // Without it, Android would announce a hue as a percentage of its range.
        composeRule.onNodeWithText("Hue")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "218°"))

        composeRule.onNodeWithText("Lightness").performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> setProgress(150f) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Lightness").assert(hasText("100%"))
        composeRule.onNodeWithText("#FFFFFF").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun launcherAndPanelStayLegibleWhileLightnessIsAdjusted() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()
        // The scrim dims the Launcher: the message is compared with the Wallpaper around it.
        assertTrue(emptyMessagePixels().maxOf(::brightness) > brightness(wallpaperPixel()))

        composeRule.onNodeWithText("Lightness").requestFocus()
            .performSemanticsAction(SemanticsActions.SetProgress) { setProgress -> setProgress(100f) }
        composeRule.waitForIdle()

        assertTrue(emptyMessagePixels().minOf(::brightness) < brightness(wallpaperPixel()))
        assertTextIsLegible(panelPixel(), focusedRowPixel("Lightness"))
    }

    @Test
    fun sliderTracksShowTheColorsTheyLeadTo() {
        storeSolidWallpaper(Green)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        openColorLevel()

        // Thumbs stand at a third of Hue, the end of Saturation and a quarter of Lightness.
        val hue = trackPixels("Hue")
        for (color in listOf(Color.RED, Color.YELLOW, Color.CYAN, Color.BLUE, Color.MAGENTA)) {
            assertTrue(Integer.toHexString(color), hue.any { pixel -> isNear(color, pixel) })
        }
        val saturation = trackPixels("Saturation")
        assertTrue(saturation.any { pixel -> isNear(0xFF404040.toInt(), pixel) })
        assertTrue(saturation.any { pixel -> isNear(0xFF206020.toInt(), pixel) })
        val lightness = trackPixels("Lightness")
        for (color in listOf(Color.BLACK, Color.GREEN, Color.WHITE)) {
            assertTrue(Integer.toHexString(color), lightness.any { pixel -> isNear(color, pixel) })
        }
    }

    @Test
    fun selectingImageDocumentImportsAndAppliesWallpaperImmediately() {
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        launchLauncher()
        openSettings()

        val picker = openImagePicker()
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.action)
        assertEquals(
            listOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif"),
            picker.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList(),
        )
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Color").assertIsFocused()
        completeSuccessfulImageSelection(picker, document)

        composeRule.onNodeWithText("Custom image").assertIsSelected().assertIsFocused()
        composeRule.onNodeWithText("Color").assertIsNotSelected()
        composeRule.onNodeWithText("Change image…").assertIsDisplayed()
        // Red, darkened until white text is legible on a focused row, with 8% white.
        assertColorNear(0xFFBD1414.toInt(), panelPixel())
        composeRule.onNodeWithText("Import an image…").assertDoesNotExist()
        pressBack()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Custom image"))
        pressBack()
        assertEquals(Color.RED, wallpaperPixel())
    }

    @Test
    fun imageImportedWhileCustomImageIsFocusedReplacesThePreviewedImage() {
        val red = registerTestImage(testApplication, "content://example/red", solidImage(4, 4, Color.RED))
        val green = registerTestImage(testApplication, "content://example/green", solidImage(4, 4, Color.GREEN))
        launchLauncher()
        openSettings()
        completeSuccessfulImageSelection(openImagePicker(), red)
        val picker = openImagePicker()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Custom image").assertIsFocused()

        completeImageSelection(picker, green.uri)

        composeRule.onNodeWithText("Custom image").assertIsSelected().assertIsFocused()
        assertTrue(isDimmedColor(wallpaperPixel(), Color.GREEN))
    }

    @Test
    fun imageSelectionStillAppliesAfterActivityRecreationInDocumentPicker() {
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        launchLauncher()
        openSettings()
        val picker = openImagePicker()

        composeRule.activity.recreate()
        composeRule.waitForIdle()
        completeImageSelection(picker, document.uri)
        awaitWallpaperPixel(Color.RED)

        assertEquals(Color.RED, wallpaperPixel())
        val openCount = document.openCount
        composeRule.activity.recreate()
        awaitWallpaperPixel(Color.RED)
        assertEquals(openCount, document.openCount)
    }

    @Test
    fun wallpaperLevelFocusesTheStoredImageOnceItLoads() {
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        SharedPreferencesWallpaperStore(testApplication).importImage(document.uri, width = 960, height = 540)
        val pendingIo = ArrayDeque<Runnable>()
        testApplication.ioDispatcher = Executor { pendingIo.addLast(it) }.asCoroutineDispatcher()
        launchLauncher()
        openSettings()

        openWallpaperLevel()
        composeRule.onNodeWithText("Import an image…").assertIsFocused()
        composeRule.onNodeWithText("Custom image").assertDoesNotExist()

        composeRule.runOnUiThread {
            while (pendingIo.isNotEmpty()) pendingIo.removeFirst().run()
        }
        composeRule.onNodeWithText("Custom image").assertIsSelected().assertIsFocused()
        composeRule.onNodeWithText("Change image…").assertIsDisplayed()
    }

    @Test
    fun invalidImageShowsErrorAndPreservesPreviousWallpaper() {
        val document = registerInvalidImage(testApplication, "content://example/invalid")
        storeSolidWallpaper(InkBlue)
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        val inkBlueBehindPanel = wallpaperPixel()

        completeImageSelection(openImagePicker(), document.uri)

        assertWallpaperImportFailure()
        composeRule.onNodeWithText("Color").assertIsSelected()
        composeRule.onNodeWithText("Custom image").assertDoesNotExist()
        composeRule.onNodeWithText("Import an image…").assertIsFocused()
        assertEquals(inkBlueBehindPanel, wallpaperPixel())
        closeSettingsFromWallpaper()
        assertEquals(0xFF142139.toInt(), wallpaperPixel())
    }

    @Test
    fun importedImageStaysAChoiceAfterASolidWallpaper() {
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        launchLauncher()
        openSettings()
        completeSuccessfulImageSelection(openImagePicker(), document)
        openColorLevel()
        press(Key.DirectionCenter)
        closeSettingsFromWallpaper()
        composeRule.activity.recreate()
        awaitWallpaperPixel(0xFF1A1A1A.toInt())
        openSettings()
        openWallpaperLevel()

        composeRule.onNodeWithText("Color").assertIsFocused().assertIsSelected()
        composeRule.onNodeWithText("Change image…").assertIsDisplayed()
        composeRule.onNodeWithText("Custom image").assertIsNotSelected().requestFocus()
        composeRule.waitForIdle()
        assertTrue(isDimmedColor(wallpaperPixel(), Color.RED))
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText("Custom image").assertIsSelected()
        closeSettingsFromWallpaper()
        assertEquals(Color.RED, wallpaperPixel())
    }

    @Test
    fun importedWallpaperFillsScreenWithPreservedAspectRatioAndCenterCrop() {
        val image = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
        for (x in 0 until image.width) {
            for (y in 0 until image.height) {
                image.setPixel(
                    x,
                    y,
                    when {
                        x < 100 -> Color.RED
                        x >= 300 -> Color.BLUE
                        else -> Color.GREEN
                    },
                )
            }
        }
        val document = registerTestImage(testApplication, "content://example/bands", image)
        launchLauncher()
        openSettings()
        completeSuccessfulImageSelection(openImagePicker(), document, expectedPixel = Color.GREEN)
        closeSettingsFromWallpaper()

        val inset = composeRule.activity.window.decorView.width / 20
        assertEquals(Color.GREEN, wallpaperPixel(x = inset))
        assertEquals(
            Color.GREEN,
            wallpaperPixel(x = composeRule.activity.window.decorView.width - 1 - inset),
        )
    }

    @Test
    fun refusingDefaultHomeRequestDoesNotPromptOnLaterLaunches() {
        testApplication.defaultHomeAdapter.isHeld = false
        launchLauncher()
        val request = testApplication.defaultHomeAdapter.requestIntents.single()

        shadowOf(composeRule.activity).receiveResult(
            request,
            android.app.Activity.RESULT_CANCELED,
            null,
        )
        composeRule.activity.recreate()
        composeRule.waitForIdle()

        assertEquals(1, testApplication.defaultHomeAdapter.requestIntents.size)
    }

    @Test
    fun acceptingDefaultHomeRequestUpdatesSettingsWithoutPromptingAgain() {
        testApplication.defaultHomeAdapter.isHeld = false
        launchLauncher()
        val request = testApplication.defaultHomeAdapter.requestIntents.single()
        testApplication.defaultHomeAdapter.isHeld = true

        shadowOf(composeRule.activity).receiveResult(
            request,
            android.app.Activity.RESULT_OK,
            null,
        )
        openSettings()

        composeRule.onNodeWithText("Set Tilevio as default home").assertDoesNotExist()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused()
        composeRule.activity.recreate()
        composeRule.waitForIdle()
        assertEquals(1, testApplication.defaultHomeAdapter.requestIntents.size)
    }

    @Test
    fun returningToTheLauncherRefreshesTheDefaultHomeState() {
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.hasHandledInitialRequest = true
        launchLauncher()

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        testApplication.defaultHomeAdapter.isHeld = true
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
        openSettings()

        composeRule.onNodeWithText("Set Tilevio as default home").assertDoesNotExist()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused()
    }

    @Test
    fun settingsDoesNotShowActivationForAFrameAfterTheRequestIsAccepted() {
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.hasHandledInitialRequest = true
        launchLauncher()
        openSettings()
        activateDefaultHome()
        val request = testApplication.defaultHomeAdapter.requestIntents.single()
        composeRule.mainClock.autoAdvance = false
        testApplication.defaultHomeAdapter.isHeld = true

        shadowOf(composeRule.activity).receiveResult(
            request,
            android.app.Activity.RESULT_OK,
            null,
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText("Set Tilevio as default home").assertDoesNotExist()
        composeRule.onNodeWithText("Apps").assertIsDisplayed()
        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithText("Wallpaper").assertIsFocused()
    }

    @Test
    fun mainLevelOfTheDefaultHomeListsWallpaperThenAppsWithoutConfirmation() {
        launchLauncher()
        openSettings()

        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("#1A1A1A"))
        composeRule.onNodeWithText("Set Tilevio as default home").assertDoesNotExist()
        composeRule.onNodeWithText("Default home active").assertDoesNotExist()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("Apps").assertIsFocused().assert(hasText("All visible"))
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        val tvSettings = composeRule.onNodeWithText("TV Settings").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        tvSettings.assertIsFocused()
    }

    @Test
    fun settingsOrdersMainEntriesAndFocusesDefaultHomeActivation() {
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.hasHandledInitialRequest = true
        launchLauncher()

        openSettings()

        val activation = composeRule.onNodeWithText("Set Tilevio as default home").assertIsFocused()
        val entries = listOf(
            composeRule.onNodeWithText("Settings"),
            composeRule.onNodeWithText("Wallpaper"),
            composeRule.onNodeWithText("Apps"),
            composeRule.onNodeWithText("TV Settings"),
            activation,
            composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}"),
        )
        val bounds = entries.map { it.assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        assertTrue(bounds.zipWithNext().all { (upper, lower) -> upper.bottom <= lower.top })
    }

    @Test
    fun firstLaunchShowsAMessageWhenNoActivityCanSetTheDefaultHome() {
        for (isRoleAvailable in listOf(true, false)) {
            testApplication.reset()
            testApplication.defaultHomeAdapter.isHeld = false
            testApplication.defaultHomeAdapter.isAvailable = isRoleAvailable
            shadowOf(testApplication).checkActivities(true)

            launchLauncher()

            composeRule.onNodeWithText("Couldn't open the default home settings.").assertIsDisplayed()
        }
    }

    @Test
    fun settingsShowsAMessageWhenNoActivityCanSetTheDefaultHome() {
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.isAvailable = false
        testApplication.defaultHomeAdapter.hasHandledInitialRequest = true
        launchLauncher()
        openSettings()
        shadowOf(testApplication).checkActivities(true)

        activateDefaultHome()

        assertEquals(1, testApplication.defaultHomeAdapter.homeSettingsIntents.size)
        composeRule.onNodeWithText("Couldn't open the default home settings.").assertIsDisplayed()
        composeRule.onNodeWithText("Set Tilevio as default home").assertIsFocused()
    }

    @Test
    fun imagePickerShowsAMessageWhenNoActivityHandlesIt() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        shadowOf(testApplication).checkActivities(true)

        composeRule.onNodeWithText("Import an image…").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText("Couldn't open the image picker.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+fr")
    fun frenchLocaleLocalizesTheRefusals() {
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.isAvailable = false
        shadowOf(testApplication).checkActivities(true)
        launchLauncher()
        composeRule.onNodeWithText("Impossible d’ouvrir les paramètres de l’écran d’accueil par défaut.").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Paramètres").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Paramètres de la TV").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Impossible d’ouvrir les paramètres de la TV.").assertIsDisplayed()

        openWallpaperLevel("Fond d’écran")
        composeRule.onNodeWithText("Importer une image…").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Impossible d’ouvrir le sélecteur d’images.").assertIsDisplayed()
    }

    @Test
    fun tvSettingsRowStartsTheSystemSettings() {
        launchLauncher()
        openSettings()

        openTvSettings()

        assertEquals(Settings.ACTION_SETTINGS, shadowOf(composeRule.activity).nextStartedActivity.action)
    }

    @Test
    fun tvSettingsShowsAMessageWhenNoActivityHandlesIt() {
        launchLauncher()
        openSettings()
        shadowOf(testApplication).checkActivities(true)

        openTvSettings()

        composeRule.onNodeWithText("Couldn't open the TV settings.").assertIsDisplayed()
        composeRule.onNodeWithText("TV Settings").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Apps").assertIsFocused()
    }

    @Test
    fun emptyCatalogShowsAnExplanatoryState() {
        launchLauncher()
        val emptyCatalog = composeRule.onNodeWithText(
            "No apps available to open. Install an app and return to Tilevio.",
        )

        emptyCatalog.assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        openSettings()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused()
        emptyCatalog.assertIsDisplayed()
        openApps()
        composeRule.onNodeWithText("Apps").assertIsDisplayed()
        pressBack()
        composeRule.onNodeWithText("Apps").assertIsFocused().assert(hasText("All visible"))
    }

    @Test
    fun settingsOverlaysTheRightThirdAndKeepsRemoteFocusInside() {
        val alpha = app("Alpha", "alpha").copy(banner = solidImage(16, 9, Color.RED))
        testApplication.launchableApps.apps = listOf(alpha)
        launchLauncher()
        val tile = composeRule.onNodeWithContentDescription("Alpha")
        val gear = composeRule.onNodeWithContentDescription("Settings")
        val tileBounds = tile.fetchSemanticsNode().boundsInRoot
        val screen = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val originalWallpaper = wallpaperPixel()

        openSettings()

        tile.assertIsDisplayed().assertIsNotFocused()
        assertEquals(tileBounds, tile.fetchSemanticsNode().boundsInRoot)
        val heading = composeRule.onNodeWithText("Settings").fetchSemanticsNode().boundsInRoot
        assertTrue(heading.left >= screen.width * 2 / 3)
        val panelEdge = (screen.width * 2 / 3).toInt()
        val dimmedWallpaper = wallpaperPixel()
        assertTrue(isDimmedColor(dimmedWallpaper, originalWallpaper))
        assertEquals(dimmedWallpaper, wallpaperPixel(x = panelEdge - 2))
        assertTrue(dimmedWallpaper != wallpaperPixel(x = panelEdge + 2))
        assertTrue(isDimmedColor(tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.5f), Color.RED))

        composeRule.onRoot().performKeyInput {
            repeat(6) {
                pressKey(Key.DirectionLeft)
                pressKey(Key.DirectionUp)
            }
            pressKey(Key.DirectionCenter)
        }

        composeRule.onNodeWithText("Color").assertIsFocused()
        tile.assertIsNotFocused()
        gear.assertIsNotFocused()
        assertEquals(emptyList<App>(), testApplication.appLauncher.launchedApps)
    }

    @Test
    fun backClosesSettingsAndFocusesTheGear() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
        openSettings()

        pressBack()

        assertEquals(false, composeRule.activity.isFinishing)
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        composeRule.onNodeWithText("Set Tilevio as default home").assertDoesNotExist()

        // The last focused Tile, not Charlie, which is nearer to the gear on screen.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
    }

    @Test
    fun backOnHomeKeepsTheLauncherVisibleAndActive() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        launchLauncher()
        val activity = composeRule.activity

        composeRule.runOnUiThread {
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        assertEquals(false, activity.isFinishing)
        assertEquals(false, activity.isDestroyed)
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
        composeRule.onNodeWithContentDescription("Settings").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun clockPrecedesSettingsWithoutJoiningRemoteNavigation() {
        launchLauncherAt(hour = 13, minute = 37, second = 42)
        val clockBounds = composeRule.onNodeWithText("13:37").fetchSemanticsNode().boundsInRoot
        val settings = composeRule.onNodeWithContentDescription("Settings")
        val settingsBounds = settings.fetchSemanticsNode().boundsInRoot

        assertEquals(true, clockBounds.left < settingsBounds.left)
        composeRule.onNodeWithText("App").assertDoesNotExist()
        settings.assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        settings.assertIsFocused()
    }

    @Test
    fun settingsGearHasTransparentRestingContainerAndVisibleFocus() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        launchLauncher()

        assertEquals(0xFF1A1A1A.toInt(), tilePixel("Settings", xFraction = 0.5f, yFraction = 0.02f))

        composeRule.onNodeWithContentDescription("Settings").requestFocus().assertIsFocused()

        assertEquals(Color.WHITE, tilePixel("Settings", xFraction = 0.5f, yFraction = 0.02f))
    }

    @Test
    fun settingsGearExposesAccessibleLabelWithoutVisibleText() {
        launchLauncher()

        composeRule.onNodeWithContentDescription("Settings").assertIsDisplayed().assertIsFocused()
        composeRule.onAllNodesWithText("Settings").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun settingsGearDoesNotOverlapAnyAppTile() {
        testApplication.launchableApps.apps = (1..12).map { index ->
            app("App $index", "app$index")
        }
        launchLauncher()
        val settingsBounds = composeRule.onNodeWithContentDescription("Settings")
            .fetchSemanticsNode().boundsInRoot

        composeRule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
            .fetchSemanticsNodes()
            .filterNot { node ->
                node.config[SemanticsProperties.ContentDescription].single() == "Settings"
            }
            .forEach { node ->
                val label = node.config[SemanticsProperties.ContentDescription].single()
                assertEquals("Settings overlaps $label", false, settingsBounds.overlaps(node.boundsInRoot))
            }
    }

    @Test
    fun repeatedHomeIntentsReuseLauncherAndReturnFromSettings() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        testApplication.defaultHomeAdapter.isHeld = false
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        openSettings()
        val activity = composeRule.activity
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

        composeRule.runOnUiThread {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.callActivityOnNewIntent(activity, homeIntent)
            instrumentation.callActivityOnNewIntent(activity, homeIntent)
        }
        composeRule.waitForIdle()

        assertEquals(activity, composeRule.activity)
        assertEquals(1, testApplication.defaultHomeAdapter.requestIntents.size)
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
    }

    @Test
    fun coldLaunchFocusesTheFirstApp() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))

        launchLauncher()

        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
    }

    @Test
    fun firstTileGetsTheFocusOnceTheAppsAreLoaded() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        testApplication.inputSource.inputs = listOf(console)
        val pendingIo = ArrayDeque<Runnable>()
        testApplication.ioDispatcher = Executor { pendingIo.addLast(it) }.asCoroutineDispatcher()
        launchLauncher()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()

        composeRule.runOnUiThread {
            while (pendingIo.isNotEmpty()) pendingIo.removeFirst().run()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
    }

    @Test
    fun remoteInputOpensSettingsAndActivatesDefaultHome() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.hasHandledInitialRequest = true
        launchLauncher()

        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEquals(1, testApplication.defaultHomeAdapter.requestIntents.size)
    }

    @Test
    fun remoteInputLeavesSettingsButtonAndReturnsToApp() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun remoteInputReturnsLeftFromSettingsToThePreviousTile() {
        testApplication.launchableApps.apps = (1..5).map { index ->
            app("App $index", "app$index")
        }
        launchLauncher()
        val lastTile = composeRule.onNodeWithContentDescription("App 5")
        repeat(4) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        }
        lastTile.assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }

        lastTile.assertIsFocused()
    }

    @Test
    fun remoteInputMovesFocusAndOpensTheFocusedApp() {
        testApplication.launchableApps.apps = listOf(
            app("Alpha", "alpha"),
            app("Bravo", "bravo"),
        )

        launchLauncher()

        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEquals(
            ComponentName("example.bravo", "example.bravo.TvActivity"),
            testApplication.appLauncher.launchedApps.single().componentName,
        )
    }

    @Test
    @Config(qualifiers = "+en")
    fun longPressOnATileOpensItsMenuUnderTheTileWithoutOpeningTheApp() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        longPressOk()

        assertEquals(emptyList<App>(), testApplication.appLauncher.launchedApps)
        val tile = composeRule.onNodeWithContentDescription("Bravo").fetchSemanticsNode().boundsInRoot
        val move = composeRule.onNodeWithText("Move").assertIsFocused().fetchSemanticsNode().boundsInRoot
        assertTrue(move.top >= tile.bottom)
        assertTrue(move.left >= tile.left && move.left < tile.right)
        assertDisplayedInOrder("Move", "Hide", "Info")
    }

    @Test
    @Config(qualifiers = "+en")
    fun tileMenuOfABottomTileOpensAboveItOnScreen() {
        testApplication.launchableApps.apps = (1..20).map { number ->
            app("App ${number.toString().padStart(2, '0')}", "app$number")
        }
        launchLauncher()
        composeRule.onRoot().performKeyInput { repeat(3) { pressKey(Key.DirectionDown) } }
        composeRule.onNodeWithContentDescription("App 16").assertIsFocused()

        longPressOk()

        val tile = composeRule.onNodeWithContentDescription("App 16").fetchSemanticsNode().boundsInRoot
        val screen = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val move = composeRule.onNodeWithText("Move").assertIsFocused().fetchSemanticsNode().boundsInRoot
        val info = composeRule.onNodeWithText("Info").fetchSemanticsNode().boundsInRoot
        assertTrue(info.bottom <= tile.top)
        assertTrue(move.top >= screen.top)
        assertDisplayedInOrder("Move", "Hide", "Info")
    }

    @Test
    @Config(qualifiers = "+en")
    fun moveLiftsTheTileAndOkKeepsItsNewPlace() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        launchLauncher()
        val restingBounds = composeRule.onNodeWithContentDescription("Alpha").fetchSemanticsNode().boundsInRoot

        startMoveFromTheTileMenu()

        composeRule.onNodeWithText("Hide").assertDoesNotExist()
        composeRule.onNodeWithText(MOVE_HINT).assertIsDisplayed()
        val liftedBounds = composeRule.onNodeWithContentDescription("Alpha").assertIsFocused().fetchSemanticsNode().boundsInRoot
        assertTrue(liftedBounds.width > restingBounds.width)
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionLeft)
        }
        assertEquals(listOf("Bravo", "Alpha", "Charlie"), visibleAppNames())
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText(MOVE_HINT).assertDoesNotExist()
        assertEquals(emptyList<App>(), testApplication.appLauncher.launchedApps)
        assertEquals(listOf("example.bravo", "example.alpha", "example.charlie"), testApplication.launcherOrderStore.tileIds)
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Charlie").assertIsFocused()
    }

    @Test
    fun upAndDownMoveTheTileByARowWithinTheGrid() {
        testApplication.launchableApps.apps = (1..8).map { number -> app("App $number", "app$number") }
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        startMoveFromTheTileMenu()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        assertEquals(listOf(1, 3, 4, 5, 6, 7, 2, 8).map { "App $it" }, visibleAppNames())
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionUp)
            pressKey(Key.DirectionUp)
        }
        assertEquals(listOf(2, 1, 3, 4, 5, 6, 7, 8).map { "App $it" }, visibleAppNames())
        composeRule.onNodeWithContentDescription("App 2").assertIsFocused()
        composeRule.onNodeWithContentDescription("Settings").assertIsNotFocused()
    }

    @Test
    @Config(qualifiers = "+en")
    fun backCancelsTheMoveAndKeepsTheFocusOnTheTile() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        startMoveFromTheTileMenu()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        pressBack()

        assertEquals(false, composeRule.activity.isFinishing)
        composeRule.onNodeWithText(MOVE_HINT).assertDoesNotExist()
        assertEquals(listOf("Alpha", "Bravo"), visibleAppNames())
        assertEquals(emptyList<String>(), testApplication.launcherOrderStore.tileIds)
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
    }

    @Test
    fun arrowsMoveTheTileWhenAccessibilityStartsTheMoveFromTheGear() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        openSettings()
        pressBack()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()

        composeRule.onNodeWithContentDescription("Alpha").performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.onNodeWithText("Move").performSemanticsAction(SemanticsActions.OnClick)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        assertEquals(listOf("Bravo", "Alpha"), visibleAppNames())
    }

    @Test
    fun launcherOrderSurvivesActivityRecreationAndOrdersTheAppsLevel() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        launchLauncher()
        startMoveFromTheTileMenu()
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionCenter)
        }

        composeRule.activity.recreate()
        composeRule.waitForIdle()

        assertEquals(listOf("Bravo", "Charlie", "Alpha"), visibleAppNames())
        openSettings()
        openApps()
        val rowTops = listOf("Bravo", "Charlie", "Alpha").map { label ->
            composeRule.onNodeWithText(label).fetchSemanticsNode().boundsInRoot.top
        }
        assertEquals(rowTops.sorted(), rowTops)
    }

    @Test
    @Config(qualifiers = "+fr")
    fun frenchLocaleLocalizesTheMoveHint() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()

        startMoveFromTheTileMenu()

        composeRule.onNodeWithText("Flèches pour déplacer, OK pour valider, Retour pour annuler").assertIsDisplayed()
    }

    @Test
    fun remoteFocusStaysInsideTheTileMenu() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        longPressOk()

        composeRule.onRoot().performKeyInput {
            repeat(3) {
                pressKey(Key.DirectionUp)
                pressKey(Key.DirectionLeft)
                pressKey(Key.DirectionRight)
            }
        }
        composeRule.onNodeWithText("Move").assertIsFocused()
        composeRule.onRoot().performKeyInput {
            repeat(4) { pressKey(Key.DirectionDown) }
        }
        composeRule.onNodeWithText("Info").assertIsFocused()
        assertEquals(listOf("Alpha", "Bravo"), visibleAppNames())
        assertEquals(emptyList<App>(), testApplication.appLauncher.launchedApps)
    }

    @Test
    fun backClosesTheTileMenuAndKeepsTheFocusOnTheTile() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        longPressOk()

        pressBack()

        assertEquals(false, composeRule.activity.isFinishing)
        composeRule.onNodeWithText("Hide").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        assertEquals("Bravo", testApplication.appLauncher.launchedApps.single().label)
    }

    @Test
    @Config(qualifiers = "+en")
    fun hideFromTheTileMenuHidesTheAppAndFocusesTheNearestTile() {
        testApplication.launchableApps.apps = listOf(
            app("Alpha", "alpha"),
            app("Bravo", "bravo"),
            app("Charlie", "charlie"),
        )
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        longPressOk()

        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionCenter)
        }

        assertEquals(listOf("Alpha", "Charlie"), visibleAppNames())
        composeRule.onNodeWithText("Hide").assertDoesNotExist()
        composeRule.onNodeWithText("Bravo is hidden. To show it again: Settings, then Apps.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Charlie").assertIsFocused()
        longPressOk()
        composeRule.onNodeWithText("Move").assertIsFocused()
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionCenter)
        }
        assertEquals(listOf("Alpha"), visibleAppNames())
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()

        openSettings()
        openApps()
        changeAppVisibility("Bravo")
        composeRule.onNodeWithText("Bravo").assert(visibilityState("Shown", shown = true))
        composeRule.onNodeWithContentDescription("Bravo").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun hidingATileRightAfterMovingItFocusesTheTileNearestToItsNewPlace() {
        testApplication.launchableApps.apps = (1..15).map { number -> "%02d".format(number) }
            .map { number -> app("App $number", "app$number") }
        launchLauncher()
        startMoveFromTheTileMenu()
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionCenter)
        }
        composeRule.onNodeWithContentDescription("App 01").assertIsFocused()

        longPressOk()
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionCenter)
        }

        composeRule.onNodeWithContentDescription("App 01").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("App 12").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+fr")
    fun frenchLocaleLocalizesTheTileMenu() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        longPressOk()

        composeRule.onNodeWithText("Déplacer").assertIsFocused()
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionCenter)
        }

        composeRule.onNodeWithText(
            "Alpha est masquée. Pour l’afficher à nouveau : Paramètres, puis Applications.",
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun infoClosesTheTileMenuAndOpensTheAndroidPageOfTheApp() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        openInfoFromTheTileMenu()

        val page = shadowOf(composeRule.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page.action)
        assertEquals("package:example.bravo", page.dataString)
        composeRule.onNodeWithText("Info").assertDoesNotExist()
        leaveAndComeBack()
        assertEquals(listOf("Alpha", "Bravo", "Charlie"), visibleAppNames())
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+en")
    fun uninstallingFromTheAndroidPageFocusesTheNearestTile() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"), app("Charlie", "charlie"))
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        openInfoFromTheTileMenu()

        leaveAndComeBack {
            testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Charlie", "charlie"))
            composeRule.runOnUiThread { testApplication.packageChangeEvents.emit() }
        }

        assertEquals(listOf("Alpha", "Charlie"), visibleAppNames())
        composeRule.onNodeWithContentDescription("Charlie").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+en")
    fun infoShowsAMessageWhenTheAndroidPageCannotOpen() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        shadowOf(testApplication).checkActivities(true)

        openInfoFromTheTileMenu()

        composeRule.onNodeWithText("Couldn't open the info page for Alpha.").assertIsDisplayed()
        composeRule.onNodeWithText("Info").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+fr")
    fun frenchLocaleLocalizesInfoAndItsRefusal() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        launchLauncher()
        shadowOf(testApplication).checkActivities(true)
        longPressOk()
        composeRule.onNodeWithText("Infos").assertIsDisplayed()

        press(Key.DirectionDown, times = 2)
        press(Key.DirectionCenter)

        composeRule.onNodeWithText("Impossible d’ouvrir la page d’infos de l’application Alpha.").assertIsDisplayed()
    }

    @Test
    fun accessibilityClickOpensTile() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        launchLauncher()

        composeRule.onNodeWithContentDescription("Alpha").performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(
            ComponentName("example.alpha", "example.alpha.TvActivity"),
            testApplication.appLauncher.launchedApps.single().componentName,
        )
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun focusedWhiteBannerKeepsAVisibleContrastingEdge() {
        val banner = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha").copy(banner = banner))
        launchLauncher()
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()

        assertEquals(Color.WHITE, tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.02f))
        assertEquals(0xFF171717.toInt(), tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.04f))
    }

    @Test
    fun launchFailureRefreshesTheCatalogAndKeepsValidFocus() {
        testApplication.launchableApps.apps = listOf(
            app("Alpha", "alpha"),
            app("Bravo", "bravo"),
            app("Charlie", "charlie"),
        )
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
        testApplication.appLauncher.succeeds = false
        testApplication.launchableApps.apps = listOf(
            app("Alpha", "alpha"),
            app("Charlie", "charlie"),
        )

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText(
            "Couldn't open Bravo. The app list was refreshed.",
        ).assertIsDisplayed()
        composeRule.waitUntil {
            composeRule.onAllNodesWithContentDescription("Bravo").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithContentDescription("Charlie").assertIsFocused()
    }

    @Test
    fun backFromAppsRestoresFocusAndUpdatesTheHiddenCount() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        openSettings()

        val appsEntry = composeRule.onNodeWithText("All visible")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        appsEntry.assertIsDisplayed().assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText("Apps").assertIsDisplayed()
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
        composeRule.onNodeWithText("Alpha").assertIsFocused()
        changeAppVisibility("Alpha")
        pressBack()

        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithText("1 hidden app").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithContentDescription("Alpha").assertDoesNotExist()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        changeAppVisibility("Bravo")
        pressBack()
        composeRule.onNodeWithText("2 hidden apps").assertIsDisplayed().assertIsFocused()
        pressBack()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
    }

    @Test
    fun remoteScrollsThroughEveryAppInLauncherOrder() {
        val apps = (1..12).map { number ->
            app("App ${number.toString().padStart(2, '0')}", "app$number")
        }
        testApplication.launchableApps.apps = apps.asReversed()
        launchLauncher()
        openSettings()
        openApps()

        composeRule.onNodeWithText(apps.last().label).assertDoesNotExist()
        apps.forEachIndexed { index, app ->
            if (index > 0) {
                composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            }
            composeRule.onNodeWithText(app.label)
                .assertIsDisplayed()
                .assertIsFocused()
                .assertIsNotSelected()
                .assert(visibilityState("Shown", shown = true))
        }
    }

    @Test
    fun hidingAndShowingAppsUpdatesTheGridWithoutSaving() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        openSettings()
        openApps()

        changeAppVisibility("Alpha")

        composeRule.onNodeWithText("Alpha").assertIsFocused().assertIsSelected().assert(visibilityState("Hidden", shown = false))
        composeRule.onNodeWithText("Save").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Alpha").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Bravo").assertIsDisplayed().assertIsNotFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("Alpha").assertIsNotFocused().assertIsSelected()
        changeAppVisibility("Alpha")
        composeRule.onNodeWithText("Alpha").assertIsNotSelected().assert(visibilityState("Shown", shown = true))
        composeRule.onNodeWithContentDescription("Alpha").assertIsDisplayed().assertIsNotFocused()
        composeRule.onNodeWithContentDescription("Bravo").assertIsDisplayed().assertIsNotFocused()
        closeSettingsFromApps()

        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
    }

    @Test
    fun hiddenAppSurvivesActivityRecreation() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        openSettings()
        openApps()
        changeAppVisibility("Alpha")

        composeRule.activity.recreate()
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Alpha").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Bravo").assertIsDisplayed()
        openSettings()
        openApps()
        focusAppInSettings("Alpha")
        composeRule.onNodeWithText("Alpha").assertIsSelected()
    }

    @Test
    fun allHiddenStateKeepsSettingsAccessibleForRecovery() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        openSettings()
        openApps()
        changeAppVisibility("Alpha")
        changeAppVisibility("Bravo")

        closeSettingsFromApps()

        composeRule.onNodeWithText(
            "All Apps are hidden. Open Settings to show an App again.",
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        openSettings()
        openApps()
        changeAppVisibility("Alpha")
        closeSettingsFromApps()

        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        composeRule.onNodeWithContentDescription("Alpha").assertIsDisplayed()
        composeRule.onNodeWithText(
            "All Apps are hidden. Open Settings to show an App again.",
        ).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "+en")
    fun englishLocaleUsesEnglishResources() {
        launchLauncher()

        composeRule.onNodeWithText(
            "No apps available to open. Install an app and return to Tilevio.",
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+es")
    fun unsupportedLocaleFallsBackToEnglish() {
        launchLauncher()

        composeRule.onNodeWithText(
            "No apps available to open. Install an app and return to Tilevio.",
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        composeRule.onNodeWithContentDescription("Paramètres").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "+fr")
    fun frenchSettingsShowValuesBelowSingleLineLabels() {
        testApplication.launchableApps.apps = (1..6).map { app("App $it", "app$it") }
        repeat(6) { testApplication.appVisibilityStore.setHidden("example.app${it + 1}", true) }
        launchLauncher()
        composeRule.onNodeWithContentDescription("Paramètres").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        fun bounds(text: String) = composeRule.onNodeWithText(text, useUnmergedTree = true)
            .assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        val lineHeight = bounds("Paramètres de la TV").height
        for ((label, value) in listOf("Fond d’écran" to "#1A1A1A", "Applications" to "6 applications masquées")) {
            val title = bounds(label)
            assertEquals(label, lineHeight, title.height, 1f)
            assertTrue(value, bounds(value).top >= title.bottom)
        }
    }

    @Test
    @Config(qualifiers = "+fr")
    fun frenchLocaleLocalizesSettingsAndErrors() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.hasHandledInitialRequest = true
        launchLauncher()

        composeRule.onNodeWithContentDescription("Paramètres").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Fond d’écran").assertIsDisplayed().assert(hasText("#1A1A1A"))
        composeRule.onNodeWithText("Applications").assert(hasText("Toutes visibles"))
        composeRule.onNodeWithText("Définir Tilevio comme écran d’accueil par défaut").assertExists()
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        openWallpaperLevel("Fond d’écran")
        composeRule.onNodeWithText("Paramètres").assertIsDisplayed()
        composeRule.onNodeWithText("Couleur").assertIsFocused()
        composeRule.onNodeWithText("L’accueil montre l’aperçu. OK pour valider.").assertIsDisplayed()
        openColorLevel("Couleur")
        composeRule.onNodeWithText("Teinte").assertIsFocused().assert(hasText("0°"))
        composeRule.onNodeWithText("Saturation").assert(hasText("0\u00A0%"))
        composeRule.onNodeWithText("Luminosité").assert(hasText("10\u00A0%"))
        composeRule.onNodeWithText("L’accueil montre l’aperçu. OK pour enregistrer, Retour pour annuler.").assertIsDisplayed()
        pressBack()
        composeRule.onNodeWithText("Importer une image…").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        completeImageSelection(
            shadowOf(composeRule.activity).nextStartedActivity,
            registerInvalidImage(testApplication, "content://example/invalid").uri,
        )
        assertWallpaperImportFailure(
            "Impossible d’utiliser cette image. Le fond d’écran précédent a été conservé.",
        )
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        completeSuccessfulImageSelection(shadowOf(composeRule.activity).nextStartedActivity, document)
        composeRule.onNodeWithText("Image personnelle").assertIsSelected()
        composeRule.onNodeWithText("Changer d’image…").assertIsDisplayed()
        pressBack()
        composeRule.onNodeWithText("Fond d’écran").assert(hasText("Image personnelle"))
        openApps("Applications")
        composeRule.onNodeWithText("Applications").assertIsDisplayed()
        composeRule.onNodeWithText("Alpha").assertIsDisplayed().assert(visibilityState("Visible", shown = true))
        closeSettingsFromApps()

        testApplication.appLauncher.succeeds = false
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionCenter)
        }

        composeRule.onNodeWithText(
            "Impossible d’ouvrir Alpha. La liste des applications a été actualisée.",
        ).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+fr")
    fun frenchLocaleLocalizesEmptyStatesAndKeepsSettingsAccessible() {
        launchLauncher()
        composeRule.onNodeWithText(
            "Aucune application à ouvrir. Installez une application, puis revenez dans Tilevio.",
        ).assertIsDisplayed()

        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        composeRule.runOnUiThread { testApplication.packageChangeEvents.emit() }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Paramètres").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Paramètres").assertIsDisplayed()
        composeRule.onNodeWithText("Fond d’écran").assertIsFocused()
        openApps("Applications")
        changeAppVisibility("Alpha")
        pressBack()
        composeRule.onNodeWithText("1 application masquée").assertIsDisplayed().assertIsFocused()
        openApps("Applications")
        composeRule.onNodeWithText("Alpha").assertIsSelected().assert(visibilityState("Masquée", shown = false))
        changeAppVisibility("Bravo")
        pressBack()
        composeRule.onNodeWithText("2 applications masquées").assertIsDisplayed().assertIsFocused()
        pressBack()

        composeRule.onNodeWithText(
            "Toutes les applications sont masquées. Ouvrez les paramètres pour en afficher une à nouveau.",
        ).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Paramètres").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun appWithBannerFillsARoundedSixteenByNineTile() {
        val banner = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha").copy(banner = banner))

        launchLauncher()

        val size = composeRule.onNodeWithContentDescription("Alpha")
            .fetchSemanticsNode().size
        assertEquals(16f / 9f, size.width.toFloat() / size.height, 0.01f)
        assertEquals(Color.RED, tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.5f))
        assertEquals(Color.WHITE, tilePixel("Alpha", xFraction = 0.5f, yFraction = 0f))

        composeRule.onNodeWithContentDescription("Settings").requestFocus()

        assertEquals(Color.RED, tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.02f))
        assertEquals(0xFF1A1A1A.toInt(), tilePixel("Alpha", xFraction = 0.01f, yFraction = 0.01f))
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun nonNativeBannerKeepsItsAspectRatioWithoutCropping() {
        val banner = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
            for (x in 20 until 40) {
                for (y in 0 until 20) {
                    setPixel(x, y, Color.BLUE)
                }
            }
        }
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha").copy(banner = banner))

        launchLauncher()
        composeRule.onNodeWithContentDescription("Settings").requestFocus()

        assertEquals(Color.RED, tilePixel("Alpha", xFraction = 0.25f, yFraction = 0.5f))
        assertEquals(Color.BLUE, tilePixel("Alpha", xFraction = 0.75f, yFraction = 0.5f))
        assertEquals(0xFF1A1A1A.toInt(), tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.02f))
        assertEquals(0xFF1A1A1A.toInt(), tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.98f))
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun appWithoutBannerCentersItsOriginalIconOnTransparentSpace() {
        val icon = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.GREEN)
        }
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha").copy(icon = icon))

        launchLauncher()
        composeRule.onNodeWithContentDescription("Settings").requestFocus()

        assertEquals(Color.GREEN, tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.5f))
        assertEquals(0xFF1A1A1A.toInt(), tilePixel("Alpha", xFraction = 0.05f, yFraction = 0.5f))
        assertEquals(0xFF1A1A1A.toInt(), tilePixel("Alpha", xFraction = 0.5f, yFraction = 0.02f))
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    fun bannerBoundIsTheSizeOfTheTileOnScreen() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))

        launchLauncher()

        val displayMetrics = composeRule.activity.resources.displayMetrics
        val bannerWidth = TileGeometry.bannerWidthPx(displayMetrics.widthPixels, displayMetrics.density)
        val size = composeRule.onNodeWithContentDescription("Alpha").fetchSemanticsNode().size
        assertEquals(320, size.width)
        assertEquals(180, size.height)
        assertEquals(size.width, bannerWidth)
        assertEquals(size.height, TileGeometry.bannerHeightPx(bannerWidth))
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun nineAppsUseATopAlignedFiveColumnGridWithRegularGeometry() {
        testApplication.launchableApps.apps = (1..9).map { index ->
            app("App $index", "app$index")
        }
        launchLauncher()

        val tiles = composeRule.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription),
        ).fetchSemanticsNodes()
            .filterNot { node ->
                node.config[SemanticsProperties.ContentDescription].single() == "Settings"
            }
            .associate { node ->
                node.config[SemanticsProperties.ContentDescription].single() to node.boundsInRoot
            }
        val rows = tiles.values.groupBy { bounds -> bounds.top.toInt() }.values
            .sortedBy { row -> row.first().top }
        assertEquals(listOf(5, 4), rows.map { row -> row.size })
        val firstRow = rows[0].sortedBy { bounds -> bounds.left }
        val secondRow = rows[1].sortedBy { bounds -> bounds.left }
        val density = composeRule.activity.resources.displayMetrics.density
        val gutter = 24 * density
        val margin = 32 * density
        val rootBounds = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val expectedTileWidth = (rootBounds.width - 2 * margin - 4 * gutter) / 5

        tiles.forEach { (label, bounds) ->
            assertEquals("$label width", expectedTileWidth, bounds.width, 1f)
            assertEquals("$label ratio", 16f / 9f, bounds.width / bounds.height, 0.01f)
        }
        firstRow.zipWithNext().forEach { (left, right) ->
            assertEquals("Horizontal gutter", gutter, right.left - left.right, 1f)
        }
        assertEquals("Vertical gutter", gutter, secondRow.first().top - firstRow.first().bottom, 1f)
        secondRow.indices.forEach { index ->
            assertEquals("Incomplete-row alignment", firstRow[index].left, secondRow[index].left, 1f)
        }
        assertEquals("Left margin", margin, firstRow.first().left, 1f)
        assertEquals("Right margin", margin, rootBounds.right - firstRow.last().right, 1f)

        val settingsBounds = composeRule.onNodeWithContentDescription("Settings")
            .fetchSemanticsNode().boundsInRoot
        val bodyTop = settingsBounds.bottom + 24 * density
        val topSpace = firstRow.first().top - bodyTop
        assertEquals("Top margin", margin, topSpace, 1f)

        testApplication.launchableApps.apps += listOf(app("Bravo", "bravo"), app("Charlie", "charlie"))
        composeRule.runOnUiThread { testApplication.packageChangeEvents.emit() }
        composeRule.onNodeWithContentDescription("Charlie").assertIsDisplayed()
        tiles.forEach { (label, bounds) ->
            val updated = composeRule.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
            assertEquals("$label top after adding a third row", bounds.top, updated.top, 1f)
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun additionalRowsScrollWithoutChangingTileDimensions() {
        testApplication.launchableApps.apps = (1..25).map { index ->
            app("App ${index.toString().padStart(2, '0')}", "app$index")
        }
        launchLauncher()
        val initialBounds = composeRule.onNodeWithContentDescription("App 01")
            .fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithContentDescription("App 21").assertDoesNotExist()

        repeat(4) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }

        composeRule.onNodeWithContentDescription("App 21").assertIsDisplayed().assertIsFocused()
        val scrolledBounds = composeRule.onNodeWithContentDescription("App 21")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(initialBounds.width, scrolledBounds.width, 1f)
        assertEquals(initialBounds.height, scrolledBounds.height, 1f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun singleUpFromSecondRowStopsOnFirstTile() {
        testApplication.launchableApps.apps = (1..6).map { app("App $it", "app$it") }
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("App 6").assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithContentDescription("Settings").assertIsNotFocused()
        composeRule.onNodeWithContentDescription("App 1").assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp")
    fun remoteNavigationUsesAndActivatesTheIncompleteFinalRow() {
        testApplication.launchableApps.apps = (1..9).map { index ->
            app("App $index", "app$index")
        }
        launchLauncher()
        repeat(3) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        }
        composeRule.onNodeWithContentDescription("App 4").assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("App 9").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.onNodeWithContentDescription("App 8").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("App 9").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithContentDescription("App 4").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEquals(
            ComponentName("example.app9", "example.app9.TvActivity"),
            testApplication.appLauncher.launchedApps.single().componentName,
        )
    }

    @Test
    fun tilesExposeAccessibleAppNamesWithoutVisibleText() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()

        composeRule.onNodeWithContentDescription("Alpha").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Alpha").assertDoesNotExist()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Bravo").assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithText("Bravo").assertDoesNotExist()
    }

    @Test
    fun inputsFollowTheAppsUnderTheirVisibleNameAndOkOpensThem() {
        testApplication.launchableApps.apps = listOf(app("Zulu", "zulu"), app("Alpha", "alpha"))
        testApplication.inputSource.inputs = listOf(hdmi3, console)
        launchLauncher()
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()

        press(Key.DirectionRight, times = 2)
        composeRule.onNodeWithText("HDMI 3").assertIsDisplayed().assertIsFocused()
        press(Key.DirectionRight)
        composeRule.onNodeWithText("PlayStation 5").assertIsDisplayed().assertIsFocused()
        press(Key.DirectionCenter)

        assertEquals(listOf(console), testApplication.inputSource.openedInputs)
        assertEquals(emptyList<App>(), testApplication.appLauncher.launchedApps)
    }

    @Test
    @Config(qualifiers = "+en")
    fun refusedInputShowsAMessageAndKeepsTheFocus() {
        testApplication.inputSource.inputs = listOf(console)
        testApplication.inputSource.succeeds = false
        launchLauncher()

        press(Key.DirectionCenter)

        composeRule.onNodeWithText("Couldn't open PlayStation 5.").assertIsDisplayed()
        composeRule.onNodeWithText("PlayStation 5").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+fr")
    fun frenchLocaleLocalizesTheRefusalOfAnInput() {
        testApplication.inputSource.inputs = listOf(console)
        testApplication.inputSource.succeeds = false
        launchLauncher()

        press(Key.DirectionCenter)

        composeRule.onNodeWithText("Impossible d’ouvrir PlayStation 5.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "+en")
    fun tileMenuOfAnInputListsMoveAndHideOnly() {
        testApplication.inputSource.inputs = listOf(console)
        launchLauncher()

        longPressOk()

        composeRule.onNodeWithText("Move").assertIsFocused()
        composeRule.onNodeWithText("Hide").assertIsDisplayed()
        composeRule.onNodeWithText("Info").assertDoesNotExist()
        assertEquals(emptyList<Input>(), testApplication.inputSource.openedInputs)
    }

    @Test
    fun movedInputKeepsItsPlaceAfterAnUnplugAndARestart() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        testApplication.inputSource.inputs = listOf(console)
        launchLauncher()
        press(Key.DirectionRight, times = 2)
        startMoveFromTheTileMenu()
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        composeRule.onNodeWithText("PlayStation 5").assertIsFocused()

        changeInputs()
        composeRule.activity.recreate()
        composeRule.waitForIdle()
        changeInputs(console)

        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
        press(Key.DirectionRight)
        composeRule.onNodeWithText("PlayStation 5").assertIsFocused()
        press(Key.DirectionRight)
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+en")
    fun hiddenInputIsCountedAndShownAgainFromTheAppsLevel() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        testApplication.inputSource.inputs = listOf(console)
        testApplication.launcherOrderStore.store(listOf("example.alpha", console.id, "example.bravo"))
        launchLauncher()
        press(Key.DirectionRight)
        longPressOk()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)

        composeRule.onNodeWithText("PlayStation 5").assertDoesNotExist()
        composeRule.onNodeWithText("PlayStation 5 is hidden. To show it again: Settings, then Apps.").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
        openSettings()
        composeRule.onNodeWithText("1 hidden app").assertIsDisplayed()
        openApps()
        assertDisplayedInOrder("Alpha", "PlayStation 5", "Bravo")
        press(Key.DirectionDown)
        composeRule.onNodeWithText("PlayStation 5").assertIsFocused().assert(visibilityState("Hidden", shown = false))
        press(Key.DirectionCenter)

        // The Tile, behind the panel, has the same text as the row.
        composeRule.onNode(hasText("PlayStation 5") and visibilityState("Shown", shown = true)).assertIsFocused()
        closeSettingsFromApps()
        composeRule.onNodeWithText("PlayStation 5").assertIsDisplayed()
    }

    @Test
    fun unpluggingTheInputOfTheTileMenuFocusesTheNearestTile() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        testApplication.inputSource.inputs = listOf(console)
        launchLauncher()
        press(Key.DirectionRight, times = 2)
        longPressOk()

        changeInputs()

        composeRule.onNodeWithText("Move").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+en")
    fun unpluggingTheMovedInputFocusesTheNearestTile() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        testApplication.inputSource.inputs = listOf(console)
        launchLauncher()
        press(Key.DirectionRight, times = 2)
        startMoveFromTheTileMenu()
        press(Key.DirectionLeft)

        changeInputs()

        composeRule.onNodeWithText("Arrows to move, OK to confirm, Back to cancel").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
        press(Key.DirectionLeft)
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
    }

    @Test
    fun unpluggingTheInputFocusedInTheAppsLevelFocusesTheNearestRow() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        testApplication.inputSource.inputs = listOf(console)
        launchLauncher()
        openSettings()
        openApps()
        press(Key.DirectionDown, times = 2)
        composeRule.onNode(hasText("PlayStation 5") and isOn()).assertIsFocused()

        changeInputs()

        composeRule.onNode(hasText("Bravo") and isOn()).assertIsFocused()
    }

    @Test
    fun homeFromAnInputReturnsTheFocusToItsTile() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        testApplication.inputSource.inputs = listOf(hdmi3, console)
        launchLauncher()
        press(Key.DirectionRight, times = 2)
        press(Key.DirectionCenter)

        leaveAndComeBack(meanwhile = ::pressHome)

        composeRule.onNodeWithText("PlayStation 5").assertIsFocused()
    }

    @Test
    fun pluggingAndUnpluggingUpdatesTheGridAndKeepsAValidFocus() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        launchLauncher()
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()

        changeInputs(hdmi3, console)
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
        press(Key.DirectionRight)
        composeRule.onNodeWithText("HDMI 3").assertIsFocused()

        changeInputs(console)
        composeRule.onNodeWithText("HDMI 3").assertDoesNotExist()
        composeRule.onNodeWithText("PlayStation 5").assertIsFocused()

        changeInputs()
        composeRule.onNodeWithText("PlayStation 5").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
    }

    @Test
    fun pluggingADeviceLeavesTheFocusOnTheGear() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        launchLauncher()
        press(Key.DirectionUp)
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()

        changeInputs(console)

        composeRule.onNodeWithText("PlayStation 5").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        press(Key.DirectionDown)
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+en")
    fun emptyStatesAppearOnlyWithoutAVisibleAppOrInput() {
        testApplication.inputSource.inputs = listOf(console)
        launchLauncher()
        composeRule.onNodeWithText(EMPTY_CATALOG).assertDoesNotExist()
        composeRule.onNodeWithText("PlayStation 5").assertIsFocused()

        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        testApplication.appVisibilityStore.setHidden("example.alpha", hidden = true)
        launchLauncher()
        composeRule.onNodeWithText(ALL_APPS_HIDDEN).assertDoesNotExist()
        composeRule.onNodeWithText("PlayStation 5").assertIsFocused()

        changeInputs()
        composeRule.onNodeWithText(ALL_APPS_HIDDEN).assertIsDisplayed()

        testApplication.launchableApps.apps = emptyList()
        changeInputs()
        composeRule.onNodeWithText(EMPTY_CATALOG).assertIsDisplayed()
    }

    @Test
    fun inputNameAndSymbolAreWhiteOnADarkWallpaperAndDarkOnALightOne() {
        testApplication.inputSource.inputs = listOf(console)
        for ((wallpaper, foreground) in listOf(Color.BLACK to Color.WHITE, Color.WHITE to DARK_FOREGROUND)) {
            storeImageWallpaper(wallpaper)
            launchLauncher()
            composeRule.onNodeWithContentDescription("Settings").requestFocus()
            val tile = composeRule.onNodeWithText("PlayStation 5").fetchSemanticsNode().boundsInRoot

            assertTrue(foreground in pixelsIn(tile.copy(bottom = tile.center.y)))
            assertTrue(foreground in pixelsIn(tile.copy(top = tile.center.y)))
        }
    }

    /** Plugs or unplugs devices so that only [inputs] remain, while the Launcher is open. */
    private fun changeInputs(vararg inputs: Input) {
        testApplication.inputSource.inputs = inputs.toList()
        composeRule.runOnUiThread { testApplication.inputSource.emit() }
        composeRule.waitForIdle()
    }

    private fun openWallpaperLevel(entryLabel: String = "Wallpaper") {
        composeRule.onNodeWithText(entryLabel).requestFocus().assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
    }

    /** Opens the sliders from the Wallpaper level. */
    private fun openColorLevel(entryLabel: String = "Color") {
        composeRule.onNodeWithText(entryLabel).requestFocus().assertIsFocused()
        press(Key.DirectionCenter)
    }

    /** The value that the Hue slider announces. */
    private fun hue(): Int = composeRule.onNodeWithText("Hue").fetchSemanticsNode()
        .config[SemanticsProperties.ProgressBarRangeInfo].current.toInt()

    private fun press(key: Key, times: Int = 1) {
        composeRule.onRoot().performKeyInput { repeat(times) { pressKey(key) } }
        composeRule.waitForIdle()
    }

    private fun assertDisplayedInOrder(vararg texts: String) {
        val bounds = texts.map { text ->
            composeRule.onNodeWithText(text).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        assertTrue(bounds.zipWithNext().all { (upper, lower) -> upper.bottom <= lower.top })
    }

    /** Runs [action], then shows a single frame and leaves the clock stopped. */
    private fun showOneFrameAfter(action: () -> Unit) {
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread(action)
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeByFrame()
    }

    private fun closeSettingsFromWallpaper() {
        pressBack()
        pressBack()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
    }

    private fun pressHome() {
        composeRule.runOnUiThread(::sendHomeIntent)
        composeRule.waitForIdle()
    }

    /** Call it on the UI thread. */
    private fun sendHomeIntent() {
        InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(
            composeRule.activity,
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        )
    }

    private fun openApps(entryLabel: String = "Apps") {
        composeRule.onNodeWithText(entryLabel).requestFocus().assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    /** The App row's visible "Shown" or "Hidden" label, and its switch on while [shown]. */
    private fun visibilityState(label: String, shown: Boolean): SemanticsMatcher =
        hasText(label) and if (shown) isOn() else isOff()

    private fun changeAppVisibility(label: String) {
        focusAppInSettings(label)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun focusAppInSettings(label: String) {
        repeat(20) {
            if (composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithText(label).requestFocus()
                return
            }
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule.onNodeWithText(label).requestFocus()
    }

    private fun pressBack() {
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }

    /** Holds OK on the focused element past the long-press duration, so that the key repeats, then releases it. */
    private fun longPressOk() {
        composeRule.onRoot().performKeyInput {
            keyDown(Key.DirectionCenter)
            advanceEventTime(ViewConfiguration.getLongPressTimeout() + 200L)
            keyUp(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
    }

    /** Opens the Tile Menu of the focused Tile and chooses Move. */
    private fun startMoveFromTheTileMenu() {
        longPressOk()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    /** Opens the Tile Menu of the focused Tile and chooses Info. */
    private fun openInfoFromTheTileMenu() {
        longPressOk()
        press(Key.DirectionDown, times = 2)
        composeRule.onNodeWithText("Info").assertIsFocused()
        press(Key.DirectionCenter)
    }

    /** Covers the Launcher with another activity, runs [meanwhile], then shows the Launcher again. */
    private fun leaveAndComeBack(meanwhile: () -> Unit = {}) {
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        meanwhile()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
    }

    private fun closeSettingsFromApps() {
        pressBack()
        pressBack()
    }

    private fun advanceTimeBy(milliseconds: Long) {
        ShadowSystemClock.advanceBy(Duration.ofMillis(milliseconds))
        composeRule.mainClock.advanceTimeBy(milliseconds)
        composeRule.waitForIdle()
    }

    private fun setSystemTime(hour: Int, minute: Int, second: Int) {
        // Robolectric serves System.currentTimeMillis() from uptime in instrumented app code only.
        val currentTime = SystemClock.uptimeMillis()
        val calendar = Calendar.getInstance().apply {
            timeInMillis = currentTime
            add(Calendar.DATE, 1)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, second)
            set(Calendar.MILLISECOND, 0)
        }
        ShadowSystemClock.advanceBy(Duration.ofMillis(calendar.timeInMillis - currentTime))
    }

    private fun launchLauncherAt(hour: Int, minute: Int, second: Int) {
        setSystemTime(hour, minute, second)
        Settings.System.putInt(testApplication.contentResolver, Settings.System.TIME_12_24, 24)
        launchLauncher()
    }

    private fun launchLauncher() {
        composeRule.activity.recreate()
        composeRule.waitForIdle()
    }

    private fun openSettings() {
        composeRule.onNodeWithContentDescription("Settings").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
    }

    private fun activateDefaultHome() {
        composeRule.onNodeWithText("Set Tilevio as default home").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun openTvSettings() {
        composeRule.onNodeWithText("TV Settings").requestFocus().assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun openImagePicker(): Intent {
        if (composeRule.onAllNodesWithText("Version ${BuildConfig.VERSION_NAME}").fetchSemanticsNodes().isNotEmpty()) {
            openWallpaperLevel()
        }
        val importLabel = if (composeRule.onAllNodesWithText("Change image…").fetchSemanticsNodes().isEmpty()) {
            "Import an image…"
        } else {
            "Change image…"
        }
        composeRule.onNodeWithText(importLabel).requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        return shadowOf(composeRule.activity).nextStartedActivity
    }

    private fun completeImageSelection(picker: Intent, uri: Uri) {
        shadowOf(composeRule.activity).receiveResult(
            picker,
            android.app.Activity.RESULT_OK,
            Intent().setData(uri),
        )
        composeRule.waitForIdle()
    }

    private fun completeSuccessfulImageSelection(
        picker: Intent,
        document: TestDocument,
        expectedPixel: Int = Color.RED,
    ) {
        completeImageSelection(picker, document.uri)
        composeRule.waitUntil {
            runCatching { isDimmedColor(wallpaperPixel(), expectedPixel) }.getOrDefault(false)
        }
    }

    private fun awaitWallpaperPixel(expectedPixel: Int) {
        composeRule.waitUntil {
            runCatching { wallpaperPixel() == expectedPixel }.getOrDefault(false)
        }
    }


    private fun assertWallpaperImportFailure(
        message: String = "Couldn't use that image. Your previous Wallpaper was kept.",
    ) {
        composeRule.waitUntil {
            runCatching {
                composeRule.onNodeWithText(message).assertIsDisplayed()
            }.isSuccess
        }
    }

    /** The window as drawn now. Call it on the UI thread. */
    private fun windowBitmap(): Bitmap {
        val view = composeRule.activity.window.decorView
        return Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            .also { bitmap -> view.draw(android.graphics.Canvas(bitmap)) }
    }

    private fun wallpaperPixel(x: Int = 0, y: Int = 0): Int = composeRule.runOnUiThread {
        windowBitmap().getPixel(x, y)
    }

    private fun storeSolidWallpaper(color: WallpaperSelection.Solid) {
        testApplication.launcherDependencies.wallpaperStore.select(color)
    }

    /** Selects a [color] image as the Wallpaper. Another [store] than the Launcher's leaves it to be decoded at launch. */
    private fun storeImageWallpaper(
        color: Int,
        store: WallpaperStore = testApplication.launcherDependencies.wallpaperStore,
    ) {
        val document = registerTestImage(testApplication, "content://example/${Integer.toHexString(color)}", solidImage(4, 4, color))
        store.importImage(document.uri, width = 960, height = 540)
    }

    /** Checks the clock, the focused gear with its frame, and the message of an empty Launcher. */
    private fun assertHeaderAndMessageColor(expected: Int) {
        val gear = composeRule.onNodeWithContentDescription("Settings").assertIsFocused().fetchSemanticsNode().boundsInRoot
        assertEquals(expected, tilePixel("Settings", xFraction = 0.5f, yFraction = 0.02f))
        // A tooth of the gear, away from its frame.
        assertEquals(expected, tilePixel("Settings", xFraction = 0.5f, yFraction = 0.34f))
        val clock = Rect(gear.left - 80f, gear.top, gear.left - 16f, gear.bottom)
        assertTrue("clock", expected in pixelsIn(clock))
        assertTrue("message", expected in emptyMessagePixels())
    }

    private fun emptyMessagePixels(): List<Int> =
        pixelsIn(composeRule.onNodeWithText(EMPTY_CATALOG).fetchSemanticsNode().boundsInRoot)

    private fun pixelsIn(bounds: Rect): List<Int> = composeRule.runOnUiThread {
        val bitmap = windowBitmap()
        (bounds.top.toInt() until bounds.bottom.toInt()).flatMap { y ->
            (bounds.left.toInt() until bounds.right.toInt()).map { x -> bitmap.getPixel(x, y) }
        }
    }

    private fun brightness(pixel: Int): Int = Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)

    /** The fill of the focused row labelled [text], between its edge and its label. */
    private fun focusedRowPixel(text: String): Int {
        val row = composeRule.onNodeWithText(text).assertIsFocused().fetchSemanticsNode().boundsInRoot
        return wallpaperPixel(x = row.left.toInt() + 6, y = row.center.y.toInt())
    }

    /** Checks white text (4.5:1) and secondary text, white at 66% (3:1), on a [surface] and a [focusedRow]. */
    private fun assertTextIsLegible(surface: Int, focusedRow: Int) {
        for (background in listOf(surface, focusedRow)) {
            val name = Integer.toHexString(background)
            val primary = ColorUtils.calculateContrast(Color.WHITE, background)
            assertTrue("white on $name: $primary", primary >= 4.5)
            val secondary = ColorUtils.calculateContrast(Color.argb(168, 255, 255, 255), background)
            assertTrue("secondary on $name: $secondary", secondary >= 3.0)
        }
    }

    /** The pixels along the track of the slider labelled [name], whose center line is 8dp above its bottom padding. */
    private fun trackPixels(name: String): List<Int> {
        val slider = composeRule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot
        return pixelsIn(Rect(slider.left, slider.bottom - 16f, slider.right, slider.bottom - 15f))
    }

    private fun isNear(expected: Int, actual: Int): Boolean =
        listOf(Color::red, Color::green, Color::blue).all { channel -> abs(channel(expected) - channel(actual)) <= 6 }

    /** The top-right corner of the Settings panel, above its heading. */
    private fun panelPixel(): Int = wallpaperPixel(x = composeRule.activity.window.decorView.width - 1)

    private fun isDimmedColor(actual: Int, original: Int): Boolean =
        listOf(Color::red, Color::green, Color::blue).all { channel ->
            val originalValue = channel(original)
            val actualValue = channel(actual)
            if (originalValue == 0) actualValue == 0 else actualValue in 1 until originalValue
        }

    private fun tilePixel(label: String, xFraction: Float, yFraction: Float): Int =
        composeRule.runOnUiThread {
            val bounds = composeRule.onNodeWithContentDescription(label)
                .fetchSemanticsNode().boundsInRoot
            val bitmap = windowBitmap()
            bitmap.getPixel(
                (bounds.left + bounds.width * xFraction).toInt(),
                (bounds.top + bounds.height * yFraction).toInt(),
            )
        }

    /** The App names of the Tiles on screen, in reading order. */
    private fun visibleAppNames(): List<String> = composeRule
        .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
        .fetchSemanticsNodes()
        .sortedWith(compareBy({ node -> node.boundsInRoot.center.y.toInt() }, { node -> node.boundsInRoot.center.x }))
        .map { node -> node.config[SemanticsProperties.ContentDescription].single() }
        .filterNot { label -> label == "Settings" || label == "Paramètres" }

    private fun app(label: String, packageSuffix: String): App {
        val packageName = if (packageSuffix == testApplication.packageName) {
            packageSuffix
        } else {
            "example.$packageSuffix"
        }
        return App(
            componentName = ComponentName(packageName, "$packageName.TvActivity"),
            label = label,
            icon = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
        )
    }
}
