package fairylight.core.event

import fairylight.core.EventId
import fairylight.core.ZoneId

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
    /** The organizer's rule: every team phone only vibrates for alerts. */
    val silentAlarms: Boolean = false,
    /** The organizer's rule: every team phone rings at full volume, even in silent mode. Only team codes carry it. */
    val loudAlarms: Boolean = false,
    /** The organizer's rule: every team phone vibrates for alerts, also in silent mode and Do Not Disturb. Only team codes carry it. */
    val alwaysVibrate: Boolean = false,
    /** Whether team phones can report missing persons and show them. Only team codes carry it. */
    val missingPersons: Boolean = true,
    /** The organizer's rule: every team phone rings with the app's own alarm sound. */
    val defaultAlarmSound: Boolean = false,
    /** How often team phones and beacons report to the network view; shorter shows problems sooner but costs battery. */
    val heartbeatMinutes: Int = DEFAULT_HEARTBEAT_MINUTES,
    /** The zone guests are sent to when the team cannot be reached or nobody answers; null when the organizer picked none. */
    val helpPoint: ZoneId? = null,
) {
    /** The name of the [helpPoint] zone; null when there is none. */
    val helpPointName: String? get() = helpPoint?.let { zones.getOrNull(it.value) }

    /**
     * What a guest code tells of this event: neither when it was made nor its team code version, both
     * replaced by fixed values, so a new team code leaves the guest code as it is.
     */
    fun forGuests(): EventInfo = copy(createdAtMillis = 0, version = 1)

    companion object {
        const val DEFAULT_HEARTBEAT_MINUTES = 5
        val HEARTBEAT_MINUTES = 1..10
        const val MAX_NAME_LENGTH = 60
        /** What a code may carry (also events made with earlier versions). */
        const val MAX_ZONES = 32
        const val MAX_ZONE_LENGTH = 24

        /** With a single zone there is nothing to tell apart when reporting. */
        const val MIN_NEW_ZONES = 2

        /** What a new event may have: few and short zones fit on one screen when reporting. */
        const val MAX_NEW_ZONES = 20
        const val MAX_NEW_ZONE_LENGTH = 20

        /** A code is valid for at most 32 days (an end up to a month ahead plus the grace after it); also keeps time arithmetic far from overflow. */
        const val MAX_SPAN_MILLIS = 32L * 24 * 3_600_000
    }
}
