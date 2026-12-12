package dev.tilevio.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SharedPreferencesLauncherOrderStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("launcher-order", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun freshStoreHasNoLauncherOrder() {
        assertEquals(emptyList<String>(), SharedPreferencesLauncherOrderStore(context).packageNames)
    }

    @Test
    fun freshStoreRestoresTheLauncherOrder() {
        val store = SharedPreferencesLauncherOrderStore(context)
        store.store(listOf("example.alpha", "example.bravo"))
        store.store(listOf("example.zulu", "example.alpha", "example.bravo"))

        val restoredStore = SharedPreferencesLauncherOrderStore(context)

        assertEquals(listOf("example.zulu", "example.alpha", "example.bravo"), restoredStore.packageNames)
    }
}
