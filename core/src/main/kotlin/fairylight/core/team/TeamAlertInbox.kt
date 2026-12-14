package fairylight.core.team

import fairylight.core.AlertReply
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.ReplyKind
import fairylight.core.ReplyVerifier
import fairylight.core.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TeamAlertPhase { NEW, RECEIVED, COMING, RESOLVED }

/** A guest alert as a team phone sees it; [heardAtMillis] is on the monotonic clock, corrected by the carried age. */
data class TeamAlert(
    val id: MessageId,
    val zone: ZoneId?,
    val heardAtMillis: Long,
    val phase: TeamAlertPhase,
    val comingIsMe: Boolean,
    val guest: String?,
    val hasEventCode: Boolean,
    val resolvedBy: String?,
) {
    val open: Boolean get() = phase != TeamAlertPhase.RESOLVED
}

/**
 * Guest alerts of tonight's event on a team phone. Replies only count when [verifier] accepts
 * them. Messages can arrive in any order over the mesh, so replies, guest texts and
 * resolutions for alerts not heard yet are kept and applied when the alert arrives.
 * Alerts without an event code are listed (spec) but never ring: anyone could send them.
 */
class TeamAlertInbox(
    private val eventId: EventId,
    private val verifier: ReplyVerifier,
    private val clock: MonotonicClock,
) {
    private val byId = LinkedHashMap<MessageId, TeamAlert>()
    private val pending = object : LinkedHashMap<MessageId, Pending>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MessageId, Pending>): Boolean = size > MAX_PENDING
    }
    private val _alerts = MutableStateFlow<List<TeamAlert>>(emptyList())
    val alerts: StateFlow<List<TeamAlert>> = _alerts.asStateFlow()
    private val _ringing = MutableStateFlow(false)

    /** True while an alert of this event is open and nobody is coming. */
    val ringing: StateFlow<Boolean> = _ringing.asStateFlow()

    @Synchronized
    fun onDelivered(env: Envelope) {
        when (val body = env.body) {
            is GuestAlert -> onAlert(env, body)
            is AlertReply -> if (env.eventId == eventId && verifier.verify(body, env.eventId)) onReply(body)
            else -> Unit
        }
    }

    /** The first text wins: anyone with the entrance code can seal one, so a later one must not replace it. */
    @Synchronized
    fun onGuestText(alertId: MessageId, text: String) = update(alertId, Pending(guest = text))

    @Synchronized
    fun onTeamMessage(message: TeamMessage) {
        when (message) {
            is TeamMessage.AlertResolved -> update(message.alertId, Pending(phase = TeamAlertPhase.RESOLVED, resolvedBy = message.by))
            is TeamMessage.AlertZone -> update(message.alertId, Pending(zone = message.zone))
            else -> Unit
        }
    }

    @Synchronized
    fun markComing(alertId: MessageId) {
        val current = byId[alertId] ?: return
        if (current.phase == TeamAlertPhase.RESOLVED) return
        byId[alertId] = current.copy(phase = TeamAlertPhase.COMING, comingIsMe = true)
        publish()
    }

    @Synchronized
    fun phaseOf(alertId: MessageId): TeamAlertPhase? = byId[alertId]?.phase

    /** Updates kept for alerts not heard yet (debug and tests). */
    @Synchronized
    fun pendingCount(): Int = pending.size

    /** Whether this phone should confirm receipt: nobody has yet, and the alert belongs to this event. */
    @Synchronized
    fun needsReceived(alertId: MessageId): Boolean = byId[alertId]?.let { it.hasEventCode && it.phase == TeamAlertPhase.NEW } == true

    private fun onAlert(env: Envelope, body: GuestAlert) {
        if (env.eventId != null && env.eventId != eventId) return
        if (env.id in byId) return
        var alert = TeamAlert(
            id = env.id,
            zone = body.zone,
            heardAtMillis = clock.nowMillis() - env.ageMillis,
            phase = TeamAlertPhase.NEW,
            comingIsMe = false,
            guest = null,
            hasEventCode = env.eventId != null,
            resolvedBy = null,
        )
        pending.remove(env.id)?.let { alert = it.applyTo(alert) }
        byId[env.id] = alert
        if (!alert.hasEventCode) dropOldestWithoutCode()
        publish()
    }

    private fun onReply(reply: AlertReply) =
        update(reply.alertId, Pending(phase = if (reply.kind == ReplyKind.COMING) TeamAlertPhase.COMING else TeamAlertPhase.RECEIVED))

    private fun update(alertId: MessageId, change: Pending) {
        val current = byId[alertId]
        if (current == null) {
            pending[alertId] = pending[alertId]?.merge(change) ?: change
            return
        }
        byId[alertId] = change.applyTo(current)
        publish()
    }

    /** Anyone can send alerts without an event code, so only the newest few are kept. */
    private fun dropOldestWithoutCode() {
        val withoutCode = byId.values.filter { !it.hasEventCode }
        if (withoutCode.size > MAX_WITHOUT_CODE) withoutCode.minByOrNull { it.heardAtMillis }?.let { byId.remove(it.id) }
    }

    /** What is known about an alert before (or besides) the alert itself: plain data, so it stays small. */
    private data class Pending(
        val guest: String? = null,
        val phase: TeamAlertPhase? = null,
        val resolvedBy: String? = null,
        val zone: ZoneId? = null,
    ) {
        fun merge(next: Pending) = Pending(
            guest = guest ?: next.guest,
            phase = listOfNotNull(phase, next.phase).maxOrNull(),
            resolvedBy = resolvedBy ?: next.resolvedBy,
            zone = zone ?: next.zone,
        )

        fun applyTo(alert: TeamAlert): TeamAlert {
            val newPhase = listOfNotNull(alert.phase, phase).max()
            return alert.copy(
                guest = alert.guest ?: guest,
                phase = newPhase,
                resolvedBy = alert.resolvedBy ?: resolvedBy,
                // A zone from the alert itself wins; otherwise the first one added by the team.
                zone = alert.zone ?: zone,
            )
        }
    }

    companion object {
        const val MAX_PENDING = 256
        const val MAX_WITHOUT_CODE = 20
    }

    private fun publish() {
        _alerts.value = byId.values.sortedWith(compareBy<TeamAlert> { !it.open }.thenByDescending { it.heardAtMillis })
        _ringing.value = byId.values.any { it.hasEventCode && (it.phase == TeamAlertPhase.NEW || it.phase == TeamAlertPhase.RECEIVED) }
    }
}
