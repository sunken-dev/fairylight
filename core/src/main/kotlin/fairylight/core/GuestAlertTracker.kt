package fairylight.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class GuestPhase { IDLE, SENT, RECEIVED, COMING, RESOLVED }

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
    /** Every call sent since the last "I'm okay now" (calling again keeps the earlier ones open on team phones). */
    val calls: List<OwnCall> = emptyList(),
    /** When the guest last said "I'm okay now", on the monotonic clock; cleared after a short while or by the next call. */
    val cancelledAtMillis: Long? = null,
    /** Cancels sent tonight, kept so they can be offered again after a restart. */
    val sentCancels: List<GuestCancel> = emptyList(),
) {
    /** An open call that this phone can take back. */
    val canCancel: Boolean get() = phase != GuestPhase.IDLE && phase != GuestPhase.RESOLVED && calls.any { it.provable }
}

/**
 * The guest's view of their own alert. RECEIVED, COMING and RESOLVED are only entered on a reply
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
            val earlier = if (it.phase == GuestPhase.IDLE || it.phase == GuestPhase.RESOLVED) emptyList() else it.calls
            it.copy(
                calls = (earlier + listOfNotNull(cancelSecret?.let { secret -> OwnCall(alert.id, secret) })).takeLast(MAX_OWN_CALLS),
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
        if (current.alertId != reply.alertId || current.phase == GuestPhase.IDLE || current.phase == GuestPhase.RESOLVED) return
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
            ReplyKind.RESOLVED -> _state.update { it.copy(phase = GuestPhase.RESOLVED, showFallback = false) }
        }
    }

    /** Takes back every open call on the guest's word; empty when nothing open can be taken back. */
    @Synchronized
    fun cancel(): List<GuestCancel> {
        val s = _state.value
        if (!s.canCancel) return emptyList()
        val cancels = s.calls.filter { it.provable }.map { GuestCancel(it.id, it.secret) }
        _state.update {
            GuestAlertState(
                noPeersNearby = it.noPeersNearby,
                hasEventCode = it.hasEventCode,
                cancelledAtMillis = clock.nowMillis(),
                sentCancels = (it.sentCancels + cancels).takeLast(MAX_SENT_CANCELS),
            )
        }
        return cancels
    }

    /** Back to no alert once the guest has read that the team resolved it; an alert still open stays. */
    @Synchronized
    fun dismissResolved() {
        _state.update {
            if (it.phase != GuestPhase.RESOLVED) it else GuestAlertState(noPeersNearby = it.noPeersNearby, hasEventCode = it.hasEventCode, sentCancels = it.sentCancels)
        }
    }

    /** Cancels sent before a restart, to keep offering them. */
    @Synchronized
    fun restoreSentCancels(cancels: List<GuestCancel>) {
        _state.update { it.copy(sentCancels = cancels.takeLast(MAX_SENT_CANCELS)) }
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
        val noteSince = s.cancelledAtMillis
        if (noteSince != null && overdue(now, noteSince, TAKEN_BACK_NOTE_MILLIS)) _state.update { it.copy(cancelledAtMillis = null) }
    }

    @Synchronized
    fun restore(alertId: MessageId, phase: GuestPhase, sentAtMillis: Long, receivedAtMillis: Long?, zone: ZoneId? = null, calls: List<OwnCall> = emptyList()) {
        _state.update {
            it.copy(
                calls = calls.takeLast(MAX_OWN_CALLS),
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

        /** How long "Call taken back." stays. */
        const val TAKEN_BACK_NOTE_MILLIS = 10_000L

        /** A guest can only call a few times a minute, so a handful covers every open call. */
        const val MAX_OWN_CALLS = 5
        const val MAX_SENT_CANCELS = 10
    }
}
