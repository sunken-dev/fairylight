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
) {
    companion object {
        const val MAX_NAME_LENGTH = 60
        const val MAX_ZONES = 32
        const val MAX_ZONE_LENGTH = 24
    }
}
