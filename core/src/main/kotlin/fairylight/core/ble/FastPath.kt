package fairylight.core.ble

import fairylight.core.AlertReply
import fairylight.core.CancelProof
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestCancel
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ReplyKind
import fairylight.core.ReplyVerifier

/**
 * The advertisement path for guest alerts: every phone repeats an alert it heard for five
 * minutes. An advertisement carries only a 2-byte event tag, so a heard alert gets this
 * phone's event id when the tags match and no event otherwise; its origin is unknown.
 *
 * A call stops being repeated once it is settled: someone is coming (a reply signed with the
 * event key, checked with [replyVerifier]; null without an event code), the guest took it back
 * (proven by the call's secret), or the team resolved it ([settle]). Phones that arrive later
 * get such a call by sync only.
 */
class FastPath(
    private val clock: MonotonicClock,
    private val replyVerifier: () -> ReplyVerifier? = { null },
    private val ownEvent: () -> EventId?,
) {
    private class Relayed(val advert: AlertAdvert, val since: Long)

    private val relayed = LinkedHashMap<MessageId, Relayed>()
    private val settled = LinkedHashSet<MessageId>()

    /** Takes in every message this phone passes on; only guest calls are repeated, and only until settled. */
    fun relay(envelope: Envelope) {
        when (val body = envelope.body) {
            is GuestAlert -> relayAlert(envelope, body)
            is GuestCancel -> if (CancelProof.proves(body.alertId, body.secret)) settle(body.alertId)
            is AlertReply -> if (body.kind == ReplyKind.COMING && replyVerifier()?.verify(body, envelope.eventId) == true) settle(body.alertId)
            else -> Unit
        }
    }

    /** Stops repeating the call [alertId], also when it is heard again later. */
    @Synchronized
    fun settle(alertId: MessageId) {
        relayed.remove(alertId)
        settled += alertId
        while (settled.size > MAX_SETTLED) settled.remove(settled.first())
    }

    @Synchronized
    private fun relayAlert(envelope: Envelope, body: GuestAlert) {
        if (envelope.id in relayed || envelope.id in settled) return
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
        private const val MAX_SETTLED = 64
        private val UNKNOWN_ORIGIN = PeerId(0)
    }
}
