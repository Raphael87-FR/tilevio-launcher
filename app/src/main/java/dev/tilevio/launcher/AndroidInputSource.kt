package dev.tilevio.launcher

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings

class AndroidInputSource(private val context: Context) : InputSource {
    private val manager: TvInputManager?
        get() = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager

    /**
     * The TV lists a port and the device on it as two inputs, the device with the port as its parent. The state comes
     * from the port, because the device's own is updated several seconds later.
     */
    override fun load(): List<Input> = unlessRefused(emptyList()) {
        val manager = manager ?: return emptyList()
        val (ports, devices) = manager.tvInputList
            .filter { info -> info.type == TvInputInfo.TYPE_HDMI && info.isPassthroughInput }
            .partition { info -> info.parentId == null }
        ports
            .filterNot { port -> manager.getInputState(port.id) == TvInputManager.INPUT_STATE_DISCONNECTED }
            .map { port -> port to port.name().orEmpty() }
            .sortedWith(compareBy({ (_, portName) -> portName }, { (port, _) -> port.id }))
            .map { (port, portName) ->
                // The id of a device starts with its HDMI address, so the lowest is the one plugged into the port.
                val device = devices.filter { device -> device.parentId == port.id }.minByOrNull { device -> device.id }
                Input(id = port.id, label = device?.userName() ?: port.userName() ?: device?.name() ?: portName)
            }
    }

    override fun register(onChange: () -> Unit): () -> Unit = unlessRefused({}) {
        val manager = manager ?: return {}
        val callback = object : TvInputManager.TvInputCallback() {
            override fun onInputStateChanged(inputId: String, state: Int) = onChange()
            override fun onInputAdded(inputId: String) = onChange()
            override fun onInputRemoved(inputId: String) = onChange()
            override fun onInputUpdated(inputId: String) = onChange()
            override fun onTvInputInfoUpdated(inputInfo: TvInputInfo) = onChange()
        }
        val handler = Handler(Looper.getMainLooper())
        manager.registerCallback(callback, handler)
        // The callback does not report the names that the user sets in the TV Settings.
        val userNames = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) = onChange()
        }
        context.contentResolver.registerContentObserver(Settings.Secure.getUriFor(USER_NAMES_SETTING), false, userNames)
        return {
            manager.unregisterCallback(callback)
            context.contentResolver.unregisterContentObserver(userNames)
        }
    }

    override fun open(input: Input): Boolean = openExternally {
        val intent = Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun TvInputInfo.name(): String? = loadLabel(context)?.toString()?.ifBlank { null }

    /** The name set in the TV Settings. Refusing it must not cost the Input itself. */
    private fun TvInputInfo.userName(): String? =
        unlessRefused(null) { loadCustomLabel(context)?.toString()?.ifBlank { null } }

    /** The result of [read], or [default] when the TV input service fails, which it reports as any RuntimeException. */
    private inline fun <T> unlessRefused(default: T, read: () -> T): T = try {
        read()
    } catch (_: RuntimeException) {
        default
    }

    private companion object {
        /** `Settings.Secure.TV_INPUT_CUSTOM_LABELS`, which [TvInputInfo.loadCustomLabel] reads and the SDK hides. */
        const val USER_NAMES_SETTING = "tv_input_custom_labels"
    }
}
