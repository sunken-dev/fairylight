package fairylight.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class GuestPhase { IDLE, SENT, RECEIVED, COMING }

data class GuestAlertState(
    val phase: GuestPhase = GuestPhase.IDLE,
    val alertId: MessageId? = null,
    val noPeersNearby: Boolean = false,
    val showFallback: Boolean = false,
    val hasEventCode: Boolean = false,
    val sentAtMillis: Long? = null,
    val receivedAtMillis: Long? = null,
    /** When "someone is coming" arrived, on the monotonic clock. */
    val comingAtMillis: Long? = null,
    /** The zone the alert was sent with, so it can be sent again unchanged. */
    val zone: ZoneId? = null,
    /** Proves the open call is this phone's own, to cancel it (see CancelProof); null for calls without one. */
    val cancelSecret: ByteArray? = null,
    /** When the guest last said "I'm okay now", on the monotonic clock; cleared by the next call. */
    val cancelledAtMillis: Long? = null,
)

/**
 * The guest's view of their own alert. RECEIVED and COMING are only entered on a reply
 * that names this alert and passes [verifier]; without a verifier (no event code
 * scanned yet) the alert stays SENT.
 */
class GuestAlertTracker(
    private val clock: MonotonicClock,
    private var verifier: ReplyVerifier?,
) {
    private val _state = MutableStateFlow(GuestAlertState(hasEventCode = verifier != null))
    val state: StateFlow<GuestAlertState> = _state.asStateFlow()

    @Synchronized
    fun onSent(alert: Envelope, cancelSecret: ByteArray? = null) {
        _state.update {
            it.copy(
                cancelSecret = cancelSecret,
                cancelledAtMillis = null,
                phase = GuestPhase.SENT,
                alertId = alert.id,
                showFallback = false,
                sentAtMillis = clock.nowMillis(),
                receivedAtMillis = null,
                comingAtMillis = null,
                zone = (alert.body as? GuestAlert)?.zone,
            )
        }
    }

    @Synchronized
    fun onReceived(env: Envelope) {
        val reply = env.body as? AlertReply ?: return
        val current = _state.value
        if (current.alertId != reply.alertId || current.phase == GuestPhase.IDLE) return
        val verifier = verifier ?: return
        if (!verifier.verify(reply, env.eventId)) return
        when (reply.kind) {
            ReplyKind.RECEIVED -> if (current.phase == GuestPhase.SENT) {
                _state.update {
                    it.copy(phase = GuestPhase.RECEIVED, showFallback = false, receivedAtMillis = clock.nowMillis())
                }
            }
            ReplyKind.COMING -> if (current.phase != GuestPhase.COMING) {
                _state.update { it.copy(phase = GuestPhase.COMING, showFallback = false, comingAtMillis = clock.nowMillis()) }
            }
        }
    }

    /** Ends the open call on the guest's word; null when nothing is open or the call has no proof. */
    @Synchronized
    fun cancel(): GuestCancel? {
        val s = _state.value
        if (s.phase == GuestPhase.IDLE) return null
        val id = s.alertId ?: return null
        val secret = s.cancelSecret?.takeIf { CancelProof.proves(id, it) } ?: return null
        _state.update { GuestAlertState(noPeersNearby = it.noPeersNearby, hasEventCode = it.hasEventCode, cancelledAtMillis = clock.nowMillis()) }
        return GuestCancel(id, secret)
    }

    /** Back to no alert, e.g. when tonight's event is wiped or left. */
    @Synchronized
    fun reset() {
        _state.update { GuestAlertState(noPeersNearby = it.noPeersNearby, hasEventCode = verifier != null) }
    }

    /** Adopts the verifier of a newly scanned code; an open alert stays open and can now advance. */
    @Synchronized
    fun useVerifier(verifier: ReplyVerifier?) {
        this.verifier = verifier
        _state.update { it.copy(hasEventCode = verifier != null) }
    }

    @Synchronized
    fun onPeersChanged(count: Int) {
        _state.update { it.copy(noPeersNearby = count == 0) }
    }

    @Synchronized
    fun tick() {
        val s = _state.value
        val now = clock.nowMillis()
        val overdue = when (s.phase) {
            GuestPhase.SENT -> overdue(now, s.sentAtMillis, RECEIVE_TIMEOUT_MILLIS)
            GuestPhase.RECEIVED -> overdue(now, s.receivedAtMillis ?: s.sentAtMillis, COMING_TIMEOUT_MILLIS)
            else -> false
        }
        if (overdue != s.showFallback) _state.update { it.copy(showFallback = overdue) }
    }

    @Synchronized
    fun restore(alertId: MessageId, phase: GuestPhase, sentAtMillis: Long, receivedAtMillis: Long?, zone: ZoneId? = null, cancelSecret: ByteArray? = null) {
        _state.update {
            it.copy(
                cancelSecret = cancelSecret,
                phase = phase,
                alertId = alertId,
                sentAtMillis = sentAtMillis,
                receivedAtMillis = receivedAtMillis,
                zone = zone,
                // When "coming" arrived is not kept across restarts: the findable window starts again now.
                comingAtMillis = if (phase == GuestPhase.COMING) clock.nowMillis() else null,
            )
        }
        tick()
    }

    /** A start time in the future means the monotonic clock restarted (reboot): treat as overdue. */
    private fun overdue(now: Long, since: Long?, timeout: Long): Boolean =
        since != null && (now < since || now - since >= timeout)

    companion object {
        const val RECEIVE_TIMEOUT_MILLIS = 2 * 60_000L
        const val COMING_TIMEOUT_MILLIS = 5 * 60_000L
    }
}
