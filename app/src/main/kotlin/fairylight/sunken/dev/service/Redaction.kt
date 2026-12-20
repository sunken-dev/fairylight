package fairylight.sunken.dev.service

/**
 * The masking the debug screen and the technical log share (plan D5): ids shown only as
 * [shortId]s, and Bluetooth/Wi-Fi addresses written with ':' or '-' masked by [scrub]. It does
 * not find names or texts; what is shown or logged must not contain them in the first place.
 */
object Redaction {
    /** Four hex digits of [id]: enough to tell nearby phones apart, too few to recover a radio address from. */
    fun shortId(id: Int): String = "%04x".format(id and 0xffff)

    /** [text] with every Bluetooth or Wi-Fi address in it replaced by [ADDRESS]. */
    fun scrub(text: String): String = HARDWARE_ADDRESS.replace(text, ADDRESS)

    const val ADDRESS = "<address>"
    private val HARDWARE_ADDRESS = Regex("(?<![0-9A-Fa-f][:-]?)[0-9A-Fa-f]{2}([:-])[0-9A-Fa-f]{2}(?:\\1[0-9A-Fa-f]{2}){4}(?![:-]?[0-9A-Fa-f])")
}
