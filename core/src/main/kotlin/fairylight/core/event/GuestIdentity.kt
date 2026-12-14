package fairylight.core.event

/**
 * How guests tell the team who they are, chosen per event by the organizer: the number on
 * their wristband or their name. Both are optional and sealed so only team phones can read them.
 */
enum class GuestIdentity(val wire: Byte, val maxLength: Int) {
    WRIST_NUMBER(1, maxLength = 6),
    NAME(2, maxLength = 40),
    ;

    companion object {
        fun fromWire(wire: Byte): GuestIdentity? = entries.firstOrNull { it.wire == wire }
    }
}
