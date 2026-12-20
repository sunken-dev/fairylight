package fairylight.sunken.dev.guest

import fairylight.core.CancelProof
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.WristNumber
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import fairylight.core.ZoneId
import fairylight.sunken.dev.crypto.WristNumberSealer
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/** Sends the guest's call, from the firefly or the lock-screen tile; one call at a time. */
class GuestCaller(
    private val node: MeshNode,
    private val tracker: GuestAlertTracker,
    private val eventId: () -> EventId?,
    /** Zone of the strongest anchor heard, added to the call when known. */
    private val zoneHint: () -> ZoneId?,
    /** The cancel secret must not be guessable. */
    private val random: Random = SecureRandom().asKotlinRandom(),
    /** The wristband number saved for tonight and how to seal it for the team; null sends none. */
    private val savedWristNumber: suspend () -> Pair<WristNumberSealer, String>? = { null },
) {
    private val sending = AtomicBoolean(false)
    private val _numberSentWith = MutableStateFlow<MessageId?>(null)

    /** The last call a saved wristband number went out with. */
    val numberSentWith: StateFlow<MessageId?> = _numberSentWith.asStateFlow()

    /** A call can go out when nothing is open, someone is coming, or the wait is overdue. */
    fun canCall(): Boolean {
        val state = tracker.state.value
        val waiting = state.phase == GuestPhase.SENT || state.phase == GuestPhase.RECEIVED
        return !sending.get() && (!waiting || state.showFallback)
    }

    /** Sends a call; false when one may not go out now (see [canCall]). */
    suspend fun call(): Boolean {
        if (!canCall() || !sending.compareAndSet(false, true)) return false
        try {
            val secret = CancelProof.newSecret(random)
            val event = eventId()
            // A zone number only means something within its event.
            val sent = node.send(GuestAlert(zone = event?.let { zoneHint() }), eventId = event, id = CancelProof.alertIdFor(secret))
            tracker.onSent(sent, secret)
            val alertId = sent.id
            // Saved ahead, so the guest need not type it now; sealed to this call like a typed one.
            savedWristNumber()?.let { (sealer, number) ->
                node.send(WristNumber(alertId, sealer.seal(alertId, number)), eventId = event)
                _numberSentWith.value = alertId
            }
            return true
        } finally {
            sending.set(false)
        }
    }
}
