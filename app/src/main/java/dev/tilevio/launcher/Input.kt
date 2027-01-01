package dev.tilevio.launcher

/** A device connected to an HDMI port. [id] is the port's, so that another device on the same port takes its place. */
data class Input(
    override val id: String,
    override val label: String,
) : Tile {
    override val key: String
        get() = id
}

/**
 * Whether a stored Tile id is an Input's rather than an App's, even when neither is there any more: an Input's contains
 * the component of the TV service that lists it, and a package name never contains a slash.
 */
internal fun isInputId(tileId: String): Boolean = '/' in tileId

/** The TV's Inputs. There are none when the device has no HDMI input or does not let Tilevio read them. */
interface InputSource {
    /** One Input per HDMI port with a device connected, in standby or not, ordered by port. */
    fun load(): List<Input>

    /** Calls [onChange] on the main thread when the Inputs may have changed, until the returned function is called. */
    fun register(onChange: () -> Unit): () -> Unit

    /** Shows [input] on screen, and returns whether Android accepted. */
    fun open(input: Input): Boolean
}
