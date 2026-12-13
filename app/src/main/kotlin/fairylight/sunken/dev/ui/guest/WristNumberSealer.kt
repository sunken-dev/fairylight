package fairylight.sunken.dev.ui.guest

/** Turns a wrist number into bytes only the team can read. */
fun interface WristNumberSealer {
    fun seal(number: String): ByteArray
}

/** Placeholder until event keys exist: the number travels as plain UTF-8. */
val Utf8Sealer = WristNumberSealer { it.encodeToByteArray() }
