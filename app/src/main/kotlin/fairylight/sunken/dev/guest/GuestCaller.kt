package fairylight.sunken.dev.guest

import fairylight.core.CancelProof
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.ZoneId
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
) {
    private val sending = AtomicBoolean(false)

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
            tracker.onSent(node.send(GuestAlert(zone = zoneHint()), eventId = eventId(), id = CancelProof.alertIdFor(secret)), secret)
            return true
        } finally {
            sending.set(false)
        }
    }
}
