package fairylight.sunken.dev.service

/**
 * What the debug screen and the technical log may show of a phone and its people (plan D5): no
 * names, wristband numbers, chat or note texts, event names, keys or Bluetooth/Wi-Fi addresses.
 * Ids appear only as [shortId]s.
 */
object Redaction {
    /** Four hex digits of [id]: enough to tell nearby phones apart, too few to recover a radio address from. */
    fun shortId(id: Int): String = "%04x".format(id and 0xffff)

    /** [text] with every Bluetooth or Wi-Fi address in it replaced by [ADDRESS]. */
    fun scrub(text: String): String = HARDWARE_ADDRESS.replace(text, ADDRESS)

    const val ADDRESS = "<address>"
    private val HARDWARE_ADDRESS = Regex("(?<![0-9A-Fa-f][:-]?)[0-9A-Fa-f]{2}([:-])[0-9A-Fa-f]{2}(?:\\1[0-9A-Fa-f]{2}){4}(?![:-]?[0-9A-Fa-f])")
}
