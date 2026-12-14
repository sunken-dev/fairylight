package fairylight.core.event

/**
 * The permanent code on a beacon (an anchor phone's screen or a sticker on hardware): only the
 * beacon's id, nothing secret. Assigning a zone to it is a signed or sealed team action, so
 * knowing the code gives no control over the beacon.
 */
object BeaconCode {
    private const val PREFIX = "FLB1:"
    private const val HEX_DIGITS = 16

    fun encode(id: Long): String = PREFIX + java.lang.Long.toHexString(id).padStart(HEX_DIGITS, '0')

    /** The beacon id, or null when [text] is no beacon code. */
    fun decode(text: String): Long? {
        val trimmed = text.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val hex = trimmed.removePrefix(PREFIX)
        if (hex.length != HEX_DIGITS || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return java.lang.Long.parseUnsignedLong(hex, 16)
    }
}
