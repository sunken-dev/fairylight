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
) {
    companion object {
        const val MAX_NAME_LENGTH = 60
        const val MAX_ZONES = 32
        const val MAX_ZONE_LENGTH = 24

        /** A code is valid for at most a week; also keeps time arithmetic far from overflow. */
        const val MAX_SPAN_MILLIS = 7L * 24 * 3_600_000
    }
}
