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
    fun limit(input: String): String {
        val cleaned = when (this) {
            WRIST_NUMBER -> input.filter(Char::isDigit)
            NAME, NAME_OR_NUMBER -> input.map { if (it.isISOControl()) ' ' else it }.joinToString("").replace(Regex("\\s+"), " ").trim()
        }
        if (cleaned.length <= maxLength) return cleaned
        val end = if (Character.isHighSurrogate(cleaned[maxLength - 1])) maxLength - 1 else maxLength
        return cleaned.substring(0, end).trimEnd()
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
