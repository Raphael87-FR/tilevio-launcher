package dev.tilevio.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManifestTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun homeActivityIsSingleTaskAndExcludedFromRecents() {
        val activityInfo = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)

        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, activityInfo.launchMode)
        assertEquals(
            ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS,
            activityInfo.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS,
        )
    }
}
