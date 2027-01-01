package dev.tilevio.launcher

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/** The inputs have the shape a Sony BRAVIA on Android 12 reports: see GitHub issue #120. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], shadows = [ShadowTvInputManager::class, ShadowTvInputInfo::class])
class AndroidInputSourceTest {
    private val application: TilevioApplication = ApplicationProvider.getApplicationContext()
    private var manager: TvInputManager? = Shadow.newInstanceOf(TvInputManager::class.java)
    private val tv: ShadowTvInputManager = Shadow.extract(manager)
    private val context = object : ContextWrapper(application) {
        override fun getSystemService(name: String): Any? =
            if (name == Context.TV_INPUT_SERVICE) manager else super.getSystemService(name)
    }
    private val inputSource = AndroidInputSource(context)
    private var changes = 0

    @Before
    fun setUp() {
        ShadowTvInputInfo.refusesCustomLabels = false
        tv.plug(HDMI_4, "HDMI 4")
    }

    @Test
    fun connectedAndStandbyHdmiPortsAreInputsOrderedByPort() {
        tv.plug("$SERVICE/HW2", "HDMI 1", state = TvInputManager.INPUT_STATE_CONNECTED_STANDBY)
        tv.plug("$SERVICE/HW3", "HDMI 2", state = TvInputManager.INPUT_STATE_DISCONNECTED)
        tv.plug("$SERVICE/HW4", "HDMI 3 (eARC/ARC)")
        tv.plug("$SERVICE/HW1", "AV", type = TvInputInfo.TYPE_COMPOSITE)
        tv.plug("com.example.tuner/.TunerService", "Antenna", type = TvInputInfo.TYPE_TUNER, passthrough = false)
        tv.inputs.reverse()

        assertEquals(
            listOf(
                Input("$SERVICE/HW2", "HDMI 1"),
                Input("$SERVICE/HW4", "HDMI 3 (eARC/ARC)"),
                Input(HDMI_4, "HDMI 4"),
            ),
            inputSource.load(),
        )
    }

    @Test
    fun portAndItsDeviceAreOneInputWithTheIdOfThePortAndTheNameOfTheDevice() {
        tv.plug(CONSOLE, "PlayStation 5", parentId = HDMI_4)

        assertEquals(listOf(Input(HDMI_4, "PlayStation 5")), inputSource.load())
    }

    @Test
    fun portGoneWithItsDeviceStillListedIsNotAnInput() {
        tv.inputs.clear()
        tv.plug(HDMI_4, "HDMI 4", state = TvInputManager.INPUT_STATE_DISCONNECTED)
        tv.plug(CONSOLE, "PlayStation 5", parentId = HDMI_4)

        assertEquals(emptyList<Input>(), inputSource.load())
    }

    @Test
    fun deviceNearestToThePortNamesItWhenOthersAreBehindIt() {
        tv.plug("$SERVICE/HDMI410004", "PlayStation 5", parentId = HDMI_4)
        tv.plug("$SERVICE/HDMI400005", "Receiver", parentId = HDMI_4)

        assertEquals(listOf(Input(HDMI_4, "Receiver")), inputSource.load())
    }

    @Test
    fun nameSetInTheTvSettingsWinsWhetherOnThePortOrOnTheDevice() {
        tv.inputs.clear()
        tv.plug(HDMI_4, "HDMI 4", customLabel = "Games")
        assertEquals("Games", inputSource.load().single().label)

        tv.plug(CONSOLE, "PlayStation 5", parentId = HDMI_4)
        assertEquals("Games", inputSource.load().single().label)

        tv.inputs.removeAt(1)
        tv.plug(CONSOLE, "PlayStation 5", parentId = HDMI_4, customLabel = "Console")
        assertEquals("Console", inputSource.load().single().label)
    }

    @Test
    fun blankOrRefusedNamesFallBackToTheNextOne() {
        tv.plug(CONSOLE, " ", parentId = HDMI_4, customLabel = "")
        assertEquals("HDMI 4", inputSource.load().single().label)

        ShadowTvInputInfo.refusesCustomLabels = true
        assertEquals("HDMI 4", inputSource.load().single().label)
    }

    @Test
    fun missingOrRefusingServiceMeansNoInputs() {
        tv.refuses = true
        assertEquals(emptyList<Input>(), inputSource.load())
        inputSource.register { changes++ }.invoke()

        manager = null
        assertEquals(emptyList<Input>(), inputSource.load())
        inputSource.register { changes++ }.invoke()
        assertEquals(0, changes)
    }

    @Test
    fun changesOfInputsAndOfTheirNamesAreReportedUntilUnregistered() {
        val unregister = inputSource.register { changes++ }
        val reports = listOf<() -> Unit>(
            { tv.callbacks.single().onInputAdded(HDMI_4) },
            { tv.callbacks.single().onInputStateChanged(HDMI_4, TvInputManager.INPUT_STATE_CONNECTED) },
            { tv.callbacks.single().onInputUpdated(HDMI_4) },
            { tv.callbacks.single().onTvInputInfoUpdated(tv.inputs.first()) },
            { tv.callbacks.single().onInputRemoved(HDMI_4) },
            ::notifyCustomLabelsChanged,
        )
        reports.forEachIndexed { index, report ->
            report()
            assertEquals(index + 1, changes)
        }

        unregister()
        notifyCustomLabelsChanged()

        assertEquals(emptyList<TvInputManager.TvInputCallback>(), tv.callbacks)
        assertEquals(reports.size, changes)
    }

    @Test
    fun inputIsOpenedOnItsPortWithoutNamingAnApp() {
        assertTrue(inputSource.open(Input(HDMI_4, "PlayStation 5")))

        val intent = shadowOf(application).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(
            "content://android.media.tv/passthrough/com.example.tv%2F.HdmiInputService%2FHW5",
            intent.dataString,
        )
        assertEquals(null, intent.component)
        assertEquals(null, intent.`package`)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun openingFailsWhenNoActivityHandlesIt() {
        shadowOf(application).checkActivities(true)

        assertFalse(inputSource.open(Input(HDMI_4, "PlayStation 5")))
    }

    private fun notifyCustomLabelsChanged() {
        context.contentResolver.notifyChange(Settings.Secure.getUriFor("tv_input_custom_labels"), null)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private companion object {
        const val SERVICE = "com.example.tv/.HdmiInputService"
        const val HDMI_4 = "$SERVICE/HW5"
        const val CONSOLE = "$SERVICE/HDMI400004"
    }
}

/** The TV input service, which Robolectric does not simulate. */
@Implements(TvInputManager::class)
class ShadowTvInputManager {
    val inputs = mutableListOf<TvInputInfo>()
    val callbacks = mutableListOf<TvInputManager.TvInputCallback>()
    var refuses = false
    private val states = mutableMapOf<String, Int>()

    fun plug(
        id: String,
        label: String,
        parentId: String? = null,
        customLabel: String? = null,
        state: Int = TvInputManager.INPUT_STATE_CONNECTED,
        type: Int = TvInputInfo.TYPE_HDMI,
        passthrough: Boolean = true,
    ) {
        val info = Shadow.newInstanceOf(TvInputInfo::class.java)
        Shadow.extract<ShadowTvInputInfo>(info).also { shadow ->
            shadow.id = id
            shadow.label = label
            shadow.parentId = parentId
            shadow.customLabel = customLabel
            shadow.type = type
            shadow.passthrough = passthrough
        }
        inputs += info
        states[id] = state
    }

    @Implementation
    fun getTvInputList(): List<TvInputInfo> {
        if (refuses) throw SecurityException()
        return inputs.toList()
    }

    @Implementation
    fun getInputState(inputId: String): Int = states.getValue(inputId)

    @Implementation
    fun registerCallback(callback: TvInputManager.TvInputCallback, @Suppress("UNUSED_PARAMETER") handler: Handler) {
        if (refuses) throw SecurityException()
        callbacks += callback
    }

    @Implementation
    fun unregisterCallback(callback: TvInputManager.TvInputCallback) {
        callbacks -= callback
    }
}

@Implements(TvInputInfo::class)
class ShadowTvInputInfo {
    @get:Implementation
    var id: String = ""
    @get:Implementation
    var parentId: String? = null
    @get:Implementation
    var type: Int = TvInputInfo.TYPE_HDMI
    var passthrough = true
    var label: String = ""
    var customLabel: String? = null

    @Implementation
    fun isPassthroughInput(): Boolean = passthrough

    @Implementation
    fun loadLabel(@Suppress("UNUSED_PARAMETER") context: Context): CharSequence = label

    @Implementation
    fun loadCustomLabel(@Suppress("UNUSED_PARAMETER") context: Context): CharSequence? =
        if (refusesCustomLabels) throw SecurityException() else customLabel

    companion object {
        var refusesCustomLabels = false
    }
}
