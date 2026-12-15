package fairylight.core.event

import fairylight.core.EventId

/** What every phone knows about tonight's event. Times are wall-clock epoch milliseconds. */
data class EventInfo(
    val eventId: EventId,
    val name: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val version: Int,
    val zones: List<String>,
    val identity: GuestIdentity = GuestIdentity.WRIST_NUMBER,
    /** Whether a team member picks the zone of a report, or it is always their own current zone. */
    val reporterPicksZone: Boolean = true,
    /** Whether the team may send messages to every guest phone; guests ignore them when off. */
    val publicAlerts: Boolean = true,
    /** Whether team phones have the team chat. */
    val teamChat: Boolean = true,
) {
    companion object {
        const val MAX_NAME_LENGTH = 60
        /** What a code may carry (also events made with earlier versions). */
        const val MAX_ZONES = 32
        const val MAX_ZONE_LENGTH = 24

        /** What a new event may have: few and short zones fit on one screen when reporting. */
        const val MAX_NEW_ZONES = 20
        const val MAX_NEW_ZONE_LENGTH = 20

        /** A code is valid for at most a week; also keeps time arithmetic far from overflow. */
        const val MAX_SPAN_MILLIS = 7L * 24 * 3_600_000
    }
}
