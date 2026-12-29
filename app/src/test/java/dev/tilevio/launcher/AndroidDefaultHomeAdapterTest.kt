package dev.tilevio.launcher

import android.app.role.RoleManager
import android.content.Context
import android.provider.Settings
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
class AndroidDefaultHomeAdapterTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shadowRoleManager = shadowOf(context.getSystemService(RoleManager::class.java))
    private val adapter = AndroidDefaultHomeAdapter(context)

    @Test
    fun availabilityFollowsTheHomeRole() {
        assertFalse(adapter.isAvailable)

        shadowRoleManager.addAvailableRole(RoleManager.ROLE_HOME)

        assertTrue(adapter.isAvailable)
    }

    @Test
    fun holdingFollowsTheHomeRole() {
        assertFalse(adapter.isHeld)

        shadowRoleManager.addHeldRole(RoleManager.ROLE_HOME)
        assertTrue(adapter.isHeld)

        shadowRoleManager.removeHeldRole(RoleManager.ROLE_HOME)
        assertFalse(adapter.isHeld)
    }

    @Test
    fun handledInitialRequestIsRememberedByANewAdapter() {
        assertFalse(adapter.hasHandledInitialRequest)

        adapter.hasHandledInitialRequest = true

        assertTrue(AndroidDefaultHomeAdapter(context).hasHandledInitialRequest)
    }

    @Test
    fun requestIntentAsksForTheHomeRole() {
        val intent = adapter.createRequestIntent()

        assertEquals("android.app.role.action.REQUEST_ROLE", intent.action)
        assertEquals(RoleManager.ROLE_HOME, intent.getStringExtra("android.intent.extra.ROLE_NAME"))
    }

    @Test
    fun homeSettingsIntentOpensTheAndroidHomeSettings() {
        assertEquals(Settings.ACTION_HOME_SETTINGS, adapter.createHomeSettingsIntent().action)
    }
}
