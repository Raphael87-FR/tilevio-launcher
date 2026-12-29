package dev.tilevio.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidAppLauncherTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shadowApplication = shadowOf(ApplicationProvider.getApplicationContext<TilevioApplication>())
    private val mobileApp = App(
        componentName = ComponentName("example.mobile", "example.mobile.MobileActivity"),
        label = "Mobile",
        icon = solidImage(8, 8, 0),
    )

    @Test
    fun appIsOpenedOnItsOwnActivityInANewTask() {
        assertTrue(AndroidAppLauncher(context).launch(mobileApp))

        val intent = shadowApplication.nextStartedActivity
        assertEquals(mobileApp.componentName, intent.component)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun launchFailsWhenNoActivityHandlesIt() {
        shadowApplication.checkActivities(true)

        assertFalse(AndroidAppLauncher(context).launch(mobileApp))
    }
}
