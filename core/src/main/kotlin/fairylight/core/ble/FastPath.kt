package fairylight.core.ble

import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId

/**
 * The advertisement path for guest alerts: every phone repeats an alert it heard for five
 * minutes. An advertisement carries only a 2-byte event tag, so a heard alert gets this
 * phone's event id when the tags match and no event otherwise; its origin is unknown.
 */
class FastPath(private val clock: MonotonicClock, private val ownEvent: () -> EventId?) {
    private class Relayed(val advert: AlertAdvert, val since: Long)

    private val relayed = LinkedHashMap<MessageId, Relayed>()

    @Synchronized
    fun relay(envelope: Envelope) {
        val body = envelope.body as? GuestAlert ?: return
        if (envelope.id in relayed) return
        relayed[envelope.id] = Relayed(AlertAdvert(envelope.id, body.zone, envelope.hops, eventTag(envelope.eventId)), clock.nowMillis())
        // Bounded: a sender changing its address could otherwise grow the list and drown real alerts.
        while (relayed.size > MAX_RELAYED) relayed.remove(relayed.keys.first())
    }

    /** Alerts to advertise now, newest first. */
    @Synchronized
    fun current(): List<AlertAdvert> {
        val now = clock.nowMillis()
        relayed.values.removeAll { now - it.since >= MeshTiming.ALERT_RELAY_MILLIS }
        return relayed.values.sortedByDescending { it.since }.map { it.advert }
    }

    fun toEnvelope(advert: AlertAdvert): Envelope? {
        val own = ownEvent()
        val eventId = own?.takeIf { eventTag(it) == advert.eventTag }
        return Envelope(advert.alertId, eventId, UNKNOWN_ORIGIN, advert.hops, ageMillis = 0, body = GuestAlert(advert.zone))
    }

    companion object {
        const val MAX_RELAYED = 16
        private val UNKNOWN_ORIGIN = PeerId(0)
    }
}
