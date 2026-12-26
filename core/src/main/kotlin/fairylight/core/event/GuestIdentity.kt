package fairylight.core.event

/**
 * How guests tell the team who they are, chosen per event by the organizer: their name, the
 * number on their wristband, or either of the two in one field. All are optional and sealed so
 * only team phones can read them.
 */
enum class GuestIdentity(val wire: Byte, val maxLength: Int) {
    WRIST_NUMBER(1, maxLength = 6),
    NAME(2, maxLength = 40),
    NAME_OR_NUMBER(3, maxLength = 40),
    ;

    val allowsName: Boolean get() = this != WRIST_NUMBER
    val allowsNumber: Boolean get() = this != NAME

    /**
     * What may be sent: digits only for wrist numbers; otherwise free text where control
     * characters become spaces and runs of space collapse. Cut at [maxLength] UTF-16 units
     * without splitting a character in two.
     */
    fun limit(input: String): String = when (this) {
        WRIST_NUMBER -> cut(input.filter(Char::isDigit), maxLength)
        NAME, NAME_OR_NUMBER -> cleanFreeText(input, maxLength)
    }

    companion object {
        fun fromWire(wire: Byte): GuestIdentity? = entries.firstOrNull { it.wire == wire }

        /** What the organizer allowed; null when neither, which is not a valid choice. */
        fun of(name: Boolean, number: Boolean): GuestIdentity? = when {
            name && number -> NAME_OR_NUMBER
            name -> NAME
            number -> WRIST_NUMBER
            else -> null
        }
    }
}

/**
 * Free text from people: control characters become spaces, runs of space collapse, and it is
 * cut at [maxLength] UTF-16 units without splitting a character in two.
 */
fun cleanFreeText(input: String, maxLength: Int): String =
    cut(input.map { if (it.isISOControl()) ' ' else it }.joinToString("").replace(Regex("\\s+"), " ").trim(), maxLength)

/** [text] as typed, cut to [maxLength] UTF-16 units and [maxBytes] of UTF-8 without splitting a character in two. */
fun fitText(text: String, maxLength: Int, maxBytes: Int = Int.MAX_VALUE): String {
    var end = minOf(text.length, maxLength)
    while (end > 0) {
        val splits = end < text.length && Character.isHighSurrogate(text[end - 1])
        if (!splits && text.substring(0, end).encodeToByteArray().size <= maxBytes) break
        end--
    }
    return text.substring(0, end)
}

private fun cut(text: String, maxLength: Int): String {
    if (text.length <= maxLength) return text
    val end = if (Character.isHighSurrogate(text[maxLength - 1])) maxLength - 1 else maxLength
    return text.substring(0, end).trimEnd()
}
