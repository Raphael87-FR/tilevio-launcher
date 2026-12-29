@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package dev.tilevio.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.SystemClock
import android.os.Looper
import android.provider.Settings
import android.view.ViewConfiguration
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Duration
import java.util.Calendar
import java.util.concurrent.Executor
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
    fun launcherUsesDarkWallpaperByDefault() {
        launchLauncher()

        assertEquals(0xFF1A1A1A.toInt(), wallpaperPixel())
    }

    @Test
    fun wallpaperLevelListsTheChoicesInOrderAndOpensOnTheCurrentOne() {
        launchLauncher()
        openSettings()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Charcoal"))

        openWallpaperLevel()

        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
        val rows = listOf("Charcoal", "Ink blue", "Forest green", "Aubergine", "Import an image…").map { label ->
            composeRule.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        assertTrue(rows.zipWithNext().all { (upper, lower) -> upper.bottom <= lower.top })
        composeRule.onNodeWithText("Charcoal").assertIsFocused().assertIsSelected()
        composeRule.onNodeWithText("Ink blue").assertIsNotSelected()
        composeRule.onNodeWithText("Custom image").assertDoesNotExist()
        composeRule.onNodeWithText("Change image…").assertDoesNotExist()
    }

    @Test
    fun focusingAWallpaperPreviewsItAndBackShowsTheSelectedOneAgain() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        val charcoalBehindPanel = wallpaperPixel()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.onNodeWithText("Ink blue").assertIsFocused().assertIsNotSelected()
        composeRule.onNodeWithText("Charcoal").assertIsSelected()
        assertTrue(isDimmedColor(wallpaperPixel(), 0xFF14223A.toInt()))
        pressBack()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Charcoal"))
        assertEquals(charcoalBehindPanel, wallpaperPixel())
        pressBack()
        assertEquals(0xFF1A1A1A.toInt(), wallpaperPixel())
        assertEquals(
            WallpaperSelection.Solid(Wallpaper.Charcoal),
            SharedPreferencesWallpaperStore(testApplication).selection,
        )
    }

    @Test
    fun settingsPanelIsTintedWithTheWallpaperOnScreen() {
        launchLauncher()
        openSettings()
        // Charcoal #1A1A1A with 8% white.
        assertColorNear(0xFF2C2C2C.toInt(), panelPixel())
        openWallpaperLevel()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.onNodeWithText("Ink blue").assertIsFocused()
        // Ink blue #14223A with 8% white.
        assertColorNear(0xFF27344A.toInt(), panelPixel())
        pressBack()
        assertColorNear(0xFF2C2C2C.toInt(), panelPixel())
    }

    @Test
    fun settingsPanelIsTintedWithTheAverageColorOfAnImportedImage() {
        val image = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 4) for (y in 0 until 2) setPixel(x, y, if (x < 2) Color.RED else Color.BLUE)
        }
        val document = registerTestImage(testApplication, "content://example/wallpaper", image)
        launchLauncher()
        openSettings()

        completeSuccessfulImageSelection(openImagePicker(), document)

        composeRule.onNodeWithText("Custom image").assertIsSelected()
        // Half red, half blue: #800080 on average, with 8% white.
        assertColorNear(0xFF8A148A.toInt(), panelPixel())
    }

    @Test
    fun leavingTheWallpaperLevelDoesNotShowThePreviewForAFrame() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        val charcoalBehindPanel = wallpaperPixel()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("Ink blue").assertIsFocused()
        composeRule.mainClock.autoAdvance = false

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        assertEquals(charcoalBehindPanel, wallpaperPixel())
    }

    @Test
    fun homeClosesTheWallpaperLevelAndShowsTheSelectedWallpaper() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        composeRule.onRoot().performKeyInput {
            pressKey(Key.DirectionDown)
            pressKey(Key.DirectionDown)
        }
        composeRule.onNodeWithText("Forest green").assertIsFocused()

        pressHome()

        composeRule.onNodeWithText("Forest green").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        assertEquals(0xFF1A1A1A.toInt(), wallpaperPixel())
        openSettings()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Charcoal"))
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
        composeRule.onNodeWithText("Aubergine").assertIsFocused()
        completeSuccessfulImageSelection(picker, document)

        composeRule.onNodeWithText("Custom image").assertIsSelected().assertIsFocused()
        composeRule.onNodeWithText("Aubergine").assertIsNotSelected()
        composeRule.onNodeWithText("Change image…").assertIsDisplayed()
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
    fun importedWallpaperSurvivesRecreationWithoutOriginalDocument() {
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        launchLauncher()
        openSettings()
        completeSuccessfulImageSelection(openImagePicker(), document)
        pressBack()
        val openCount = document.openCount

        document.isAvailable = false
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
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        composeRule.onNodeWithText("Ink blue").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
        val inkBlueBehindPanel = wallpaperPixel()

        completeImageSelection(openImagePicker(), document.uri)

        assertWallpaperImportFailure()
        composeRule.onNodeWithText("Ink blue").assertIsSelected()
        composeRule.onNodeWithText("Custom image").assertDoesNotExist()
        composeRule.onNodeWithText("Import an image…").assertIsFocused()
        assertEquals(inkBlueBehindPanel, wallpaperPixel())
        closeSettingsFromWallpaper()
        assertEquals(0xFF14223A.toInt(), wallpaperPixel())
    }

    @Test
    fun failedSecondImportShowsErrorAndPreservesPreviousImage() {
        val first = registerTestImage(testApplication, "content://example/first", solidImage(4, 4, Color.RED))
        val second = registerTestImage(testApplication, "content://example/second", solidImage(4, 4, Color.RED))
        second.isAvailable = false
        launchLauncher()
        openSettings()
        completeSuccessfulImageSelection(openImagePicker(), first)
        val imageBehindPanel = wallpaperPixel()

        completeImageSelection(openImagePicker(), second.uri)

        assertWallpaperImportFailure()
        composeRule.onNodeWithText("Custom image").assertIsSelected()
        assertEquals(imageBehindPanel, wallpaperPixel())
        closeSettingsFromWallpaper()
        assertEquals(Color.RED, wallpaperPixel())
    }

    @Test
    fun selectingSolidWallpaperAfterImageReplacesItAcrossRecreation() {
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        launchLauncher()
        openSettings()
        completeSuccessfulImageSelection(openImagePicker(), document)

        composeRule.onNodeWithText("Forest green").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Forest green").assertIsSelected()
        composeRule.onNodeWithText("Custom image").assertIsNotSelected()
        closeSettingsFromWallpaper()
        composeRule.activity.recreate()

        awaitWallpaperPixel(0xFF14291E.toInt())
    }

    @Test
    fun importedImageStaysAChoiceAfterASolidWallpaper() {
        val document = registerTestImage(testApplication, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        launchLauncher()
        openSettings()
        completeSuccessfulImageSelection(openImagePicker(), document)
        composeRule.onNodeWithText("Forest green").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        closeSettingsFromWallpaper()
        composeRule.activity.recreate()
        awaitWallpaperPixel(0xFF14291E.toInt())
        openSettings()
        openWallpaperLevel()

        composeRule.onNodeWithText("Forest green").assertIsFocused().assertIsSelected()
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
    fun selectingWallpaperAppliesImmediatelyWithoutSave() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()

        composeRule.onNodeWithText("Ink blue").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText("Ink blue").assertIsSelected().assertIsFocused()
        composeRule.onNodeWithText("Charcoal").assertIsNotSelected()
        assertTrue(isDimmedColor(wallpaperPixel(), 0xFF14223A.toInt()))
        composeRule.onNodeWithText("Save").assertDoesNotExist()
        assertEquals(
            WallpaperSelection.Solid(Wallpaper.InkBlue),
            SharedPreferencesWallpaperStore(testApplication).selection,
        )
        pressBack()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Ink blue"))
        assertTrue(isDimmedColor(wallpaperPixel(), 0xFF14223A.toInt()))
        pressBack()
        assertEquals(0xFF14223A.toInt(), wallpaperPixel())
    }

    @Test
    fun selectedWallpaperSurvivesActivityRecreation() {
        launchLauncher()
        openSettings()
        openWallpaperLevel()
        composeRule.onNodeWithText("Aubergine").requestFocus()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.activity.recreate()

        awaitWallpaperPixel(0xFF2B1830.toInt())
        openSettings()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Aubergine"))
        openWallpaperLevel()
        composeRule.onNodeWithText("Aubergine").assertIsSelected().assertIsFocused()
    }

    @Test
    fun packageManagerLoadsOnlyTheTvEntryWithItsBannerBoundedToTheTile() {
        val packageName = "example.banner"
        val iconResource = 1001
        val bannerResource = 1002
        val icon = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.YELLOW)
        }
        val banner = Bitmap.createBitmap(384, 216, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
        }
        val packageManager = testApplication.packageManager
        val shadowPackageManager = shadowOf(packageManager)
        shadowPackageManager.installPackage(PackageInfo().apply { this.packageName = packageName })
        shadowPackageManager.addDrawableResolution(
            packageName,
            iconResource,
            BitmapDrawable(testApplication.resources, icon),
        )
        shadowPackageManager.addDrawableResolution(
            packageName,
            bannerResource,
            BitmapDrawable(testApplication.resources, banner),
        )

        fun entry(activityName: String, label: String, banner: Int = 0) = ResolveInfo().apply {
            nonLocalizedLabel = label
            activityInfo = ActivityInfo().apply {
                this.packageName = packageName
                name = "$packageName.$activityName"
                this.icon = iconResource
                this.banner = banner
            }
        }

        shadowPackageManager.addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            entry("TvActivity", "TV Alpha", bannerResource),
        )
        shadowPackageManager.addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            entry("MobileActivity", "Mobile Alpha"),
        )

        val app = AndroidLaunchableApps(packageManager, testApplication.packageName, tileWidthPx = 320).load(emptyList())
            .single { app -> app.componentName.packageName == packageName }

        assertEquals(ComponentName(packageName, "$packageName.TvActivity"), app.componentName)
        assertEquals("TV Alpha", app.label)
        assertEquals(64, app.icon.width)
        assertEquals(32, app.icon.height)
        assertEquals(Color.YELLOW, app.icon.getPixel(0, 0))
        assertEquals(320, app.banner?.width)
        assertEquals(180, app.banner?.height)
        assertEquals(Color.RED, app.banner?.getPixel(0, 0))
    }

    @Test
    fun firstLaunchRequestsAvailableDefaultHomeOnlyOnce() {
        testApplication.defaultHomeAdapter.isHeld = false

        launchLauncher()
        composeRule.activity.recreate()
        composeRule.waitForIdle()

        assertEquals(1, testApplication.defaultHomeAdapter.requestIntents.size)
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
    fun firstLaunchFallsBackToAndroidHomeSettingsWhenRoleIsUnavailable() {
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.isAvailable = false

        launchLauncher()

        assertEquals(0, testApplication.defaultHomeAdapter.requestIntents.size)
        assertEquals(
            Settings.ACTION_HOME_SETTINGS,
            testApplication.defaultHomeAdapter.homeSettingsIntents.single().action,
        )
        assertEquals(
            Settings.ACTION_HOME_SETTINGS,
            shadowOf(testApplication).nextStartedActivity.action,
        )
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

        composeRule.onNodeWithText("Wallpaper").assertIsFocused().assert(hasText("Charcoal"))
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
    fun settingsCanRequestDefaultHomeAfterInitialRefusal() {
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.hasHandledInitialRequest = true
        launchLauncher()
        openSettings()

        activateDefaultHome()

        assertEquals(1, testApplication.defaultHomeAdapter.requestIntents.size)
    }

    @Test
    fun settingsFallsBackToAndroidHomeSettingsWhenRoleIsUnavailable() {
        testApplication.defaultHomeAdapter.isHeld = false
        testApplication.defaultHomeAdapter.isAvailable = false
        testApplication.defaultHomeAdapter.hasHandledInitialRequest = true
        launchLauncher()
        openSettings()

        activateDefaultHome()

        assertEquals(0, testApplication.defaultHomeAdapter.requestIntents.size)
        assertEquals(
            Settings.ACTION_HOME_SETTINGS,
            testApplication.defaultHomeAdapter.homeSettingsIntents.single().action,
        )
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
    fun appShowsAMessageWhenNoActivityHandlesIt() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        testApplication.useAndroidAppLauncher = true
        launchLauncher()
        shadowOf(testApplication).checkActivities(true)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText("Couldn't open Alpha. The app list was refreshed.").assertIsDisplayed()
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

        composeRule.onNodeWithText("Charcoal").assertIsFocused()
        tile.assertIsNotFocused()
        gear.assertIsNotFocused()
        assertEquals(emptyList<App>(), testApplication.appLauncher.launchedApps)
    }

    @Test
    fun backClosesSettingsAndFocusesTheGear() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
        openSettings()

        pressBack()

        assertEquals(false, composeRule.activity.isFinishing)
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        composeRule.onNodeWithText("Set Tilevio as default home").assertDoesNotExist()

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
    fun homeIntentClosesTheAppsLevelAndReopeningStartsAtSettings() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))
        launchLauncher()
        openSettings()
        openApps()

        composeRule.runOnUiThread {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(
                composeRule.activity,
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            )
        }

        composeRule.onNodeWithText("Apps").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
        openSettings()
        composeRule.onNodeWithText("Wallpaper").assertIsFocused()
    }

    @Test
    fun homeActivityIsSingleTaskAndExcludedFromRecents() {
        val activityInfo = testApplication.packageManager.getActivityInfo(
            ComponentName(testApplication, MainActivity::class.java),
            0,
        )

        assertEquals(android.content.pm.ActivityInfo.LAUNCH_SINGLE_TASK, activityInfo.launchMode)
        assertEquals(
            android.content.pm.ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS,
            activityInfo.flags and android.content.pm.ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS,
        )
    }

    @Test
    fun coldLaunchFocusesTheFirstApp() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"))

        launchLauncher()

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
        val hide = composeRule.onNodeWithText("Hide").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(move.top >= tile.bottom)
        assertTrue(move.left >= tile.left && move.left < tile.right)
        assertTrue(hide.top >= move.bottom)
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
        val hide = composeRule.onNodeWithText("Hide").fetchSemanticsNode().boundsInRoot
        assertTrue(hide.bottom <= tile.top)
        assertTrue(move.top >= screen.top)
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
        assertEquals(listOf("example.bravo", "example.alpha", "example.charlie"), testApplication.launcherOrderStore.packageNames)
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
        assertEquals(emptyList<String>(), testApplication.launcherOrderStore.packageNames)
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "+en")
    fun homeCancelsTheMove() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        startMoveFromTheTileMenu()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        pressHome()

        composeRule.onNodeWithText(MOVE_HINT).assertDoesNotExist()
        assertEquals(listOf("Alpha", "Bravo"), visibleAppNames())
        assertEquals(emptyList<String>(), testApplication.launcherOrderStore.packageNames)
    }

    @Test
    @Config(qualifiers = "+en")
    fun accessibilityClickOnTheGearDoesNotOpenSettingsDuringAMove() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        startMoveFromTheTileMenu()

        val gear = composeRule.onNodeWithContentDescription("Settings").fetchSemanticsNode()
        composeRule.runOnUiThread { gear.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
        composeRule.onNodeWithText(MOVE_HINT).assertIsDisplayed()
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
            repeat(3) { pressKey(Key.DirectionDown) }
        }
        composeRule.onNodeWithText("Hide").assertIsFocused()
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
    fun homeClosesTheTileMenu() {
        testApplication.launchableApps.apps = listOf(app("Alpha", "alpha"), app("Bravo", "bravo"))
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        longPressOk()
        composeRule.onNodeWithText("Hide").assertIsDisplayed()

        pressHome()

        composeRule.onNodeWithText("Hide").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Bravo").assertIsFocused()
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
    fun mobileAppLaunchUsesTheRealAndroidAdapter() {
        testApplication.launchableApps.apps = listOf(
            app("Mobile", "mobile", televisionActivity = false),
        )
        testApplication.useAndroidAppLauncher = true
        launchLauncher()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        val launchedIntent = shadowOf(testApplication).nextStartedActivity
        assertEquals(
            ComponentName("example.mobile", "example.mobile.MobileActivity"),
            launchedIntent.component,
        )
        assertEquals(
            Intent.FLAG_ACTIVITY_NEW_TASK,
            launchedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK,
        )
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
        composeRule.mainClock.advanceTimeBy(5_000)
        composeRule.onNodeWithText(
            "Couldn't open Bravo. The app list was refreshed.",
        ).assertDoesNotExist()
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
    fun movingDownFromTheGearAfterHidingAppsUsesTheNearestAvailableTile() {
        testApplication.launchableApps.apps = listOf(
            app("Alpha", "alpha"),
            app("Bravo", "bravo"),
            app("Charlie", "charlie"),
        )
        launchLauncher()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        openSettings()
        openApps()

        changeAppVisibility("Bravo")
        closeSettingsFromApps()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("Charlie").assertIsFocused()
        openSettings()
        openApps()
        changeAppVisibility("Charlie")
        closeSettingsFromApps()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
        openSettings()
        openApps()
        changeAppVisibility("Bravo")
        closeSettingsFromApps()

        assertEquals(listOf("Alpha", "Bravo"), visibleAppNames())
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithContentDescription("Alpha").assertIsFocused()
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
        for ((label, value) in listOf("Fond d’écran" to "Anthracite", "Applications" to "6 applications masquées")) {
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
        composeRule.onNodeWithText("Fond d’écran").assertIsDisplayed().assert(hasText("Anthracite"))
        composeRule.onNodeWithText("Applications").assert(hasText("Toutes visibles"))
        composeRule.onNodeWithText("Définir Tilevio comme écran d’accueil par défaut").assertExists()
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        openWallpaperLevel("Fond d’écran")
        composeRule.onNodeWithText("Paramètres").assertIsDisplayed()
        composeRule.onNodeWithText("Anthracite").assertIsFocused()
        for (label in listOf("Bleu encre", "Vert forêt", "Aubergine")) {
            composeRule.onNodeWithText(label).assertIsDisplayed()
        }
        composeRule.onNodeWithText("L’accueil montre l’aperçu. OK pour valider.").assertIsDisplayed()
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

    private fun openWallpaperLevel(entryLabel: String = "Wallpaper") {
        composeRule.onNodeWithText(entryLabel).requestFocus().assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertDoesNotExist()
    }

    private fun closeSettingsFromWallpaper() {
        pressBack()
        pressBack()
        composeRule.onNodeWithContentDescription("Settings").assertIsFocused()
    }

    private fun pressHome() {
        composeRule.runOnUiThread {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(
                composeRule.activity,
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            )
        }
        composeRule.waitForIdle()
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

    private fun wallpaperPixel(x: Int = 0, y: Int = 0): Int = composeRule.runOnUiThread {
        val view = composeRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bitmap))
        bitmap.getPixel(x, y)
    }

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
            val view = composeRule.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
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

    private fun app(
        label: String,
        packageSuffix: String,
        televisionActivity: Boolean = true,
    ): App {
        val packageName = if (packageSuffix == testApplication.packageName) {
            packageSuffix
        } else {
            "example.$packageSuffix"
        }
        val activityName = if (televisionActivity) "TvActivity" else "MobileActivity"
        return App(
            componentName = ComponentName(packageName, "$packageName.$activityName"),
            label = label,
            icon = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888),
        )
    }
}
