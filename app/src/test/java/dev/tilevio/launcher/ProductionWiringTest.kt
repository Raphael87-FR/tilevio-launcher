@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package dev.tilevio.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Runs the Launcher on the real dependency graph, with no fake.
 *
 * The Application is named because Robolectric otherwise picks [TestTilevioApplication] by its name.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TilevioApplication::class, sdk = [35], qualifiers = "w960dp-h540dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductionWiringTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun firstLaunchOpensTheHomeSettingsWhenTheRoleIsUnavailable() {
        composeRule.waitForIdle()

        assertEquals(Settings.ACTION_HOME_SETTINGS, shadowOf(composeRule.activity).nextStartedActivity.action)
    }

    @Test
    fun appInstalledWhileTheLauncherIsOpenAppearsAndLaunches() {
        composeRule.waitForIdle()
        val application = composeRule.activity.application

        install("example.alpha", "Alpha")
        application.sendBroadcast(Intent(Intent.ACTION_PACKAGE_ADDED, Uri.parse("package:example.alpha")))
        // The real graph loads the Apps on Dispatchers.IO.
        composeRule.waitUntilExactlyOneExists(hasContentDescription("Alpha"), timeoutMillis = 10_000)
        composeRule.onNodeWithContentDescription("Alpha").requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()

        assertEquals(
            ComponentName("example.alpha", "example.alpha.TvActivity"),
            shadowOf(application).nextStartedActivity.component,
        )
    }

    private fun install(packageName: String, label: String) {
        val shadowPackageManager = shadowOf(composeRule.activity.packageManager)
        shadowPackageManager.installPackage(PackageInfo().apply { this.packageName = packageName })
        shadowPackageManager.addResolveInfoForIntent(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            ResolveInfo().apply {
                nonLocalizedLabel = label
                activityInfo = ActivityInfo().apply {
                    this.packageName = packageName
                    name = "$packageName.TvActivity"
                }
            },
        )
    }
}
