package dev.tilevio.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidPackageChangeEventsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val packageChangeEvents = AndroidPackageChangeEvents(context)
    private var changes = 0

    @Test
    fun everyKindOfPackageChangeIsReported() {
        packageChangeEvents.register { changes++ }

        listOf(
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_REPLACED,
            Intent.ACTION_PACKAGE_CHANGED,
        ).forEachIndexed { index, action ->
            broadcast(action)
            assertEquals(action, index + 1, changes)
        }
    }

    @Test
    fun nothingIsReportedAfterUnregistering() {
        val unregister = packageChangeEvents.register { changes++ }

        unregister()
        broadcast(Intent.ACTION_PACKAGE_ADDED)

        assertEquals(0, changes)
    }

    private fun broadcast(action: String) {
        context.sendBroadcast(Intent(action, Uri.parse("package:example.alpha")))
        shadowOf(Looper.getMainLooper()).idle()
    }
}
