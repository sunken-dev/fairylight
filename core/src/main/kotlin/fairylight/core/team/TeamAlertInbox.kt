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
    private val early = HashMap<MessageId, (TeamAlert) -> TeamAlert>()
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

    @Synchronized
    fun onGuestText(alertId: MessageId, text: String) = change(alertId) { it.copy(guest = text) }

    @Synchronized
    fun onTeamMessage(message: TeamMessage) {
        if (message is TeamMessage.AlertResolved) {
            change(message.alertId) { it.copy(phase = TeamAlertPhase.RESOLVED, resolvedBy = message.by) }
        }
    }

    @Synchronized
    fun markComing(alertId: MessageId) = change(alertId) {
        if (it.phase == TeamAlertPhase.RESOLVED) it else it.copy(phase = TeamAlertPhase.COMING, comingIsMe = true)
    }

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
        early.remove(env.id)?.let { alert = it(alert) }
        byId[env.id] = alert
        publish()
    }

    private fun onReply(reply: AlertReply) = change(reply.alertId) {
        when {
            it.phase == TeamAlertPhase.RESOLVED || it.phase == TeamAlertPhase.COMING -> it
            reply.kind == ReplyKind.COMING -> it.copy(phase = TeamAlertPhase.COMING)
            else -> it.copy(phase = TeamAlertPhase.RECEIVED)
        }
    }

    private fun change(alertId: MessageId, update: (TeamAlert) -> TeamAlert) {
        val current = byId[alertId]
        if (current == null) {
            val before = early[alertId]
            early[alertId] = if (before == null) update else { a -> update(before(a)) }
            return
        }
        byId[alertId] = update(current)
        publish()
    }

    private fun publish() {
        _alerts.value = byId.values.sortedWith(compareBy<TeamAlert> { !it.open }.thenByDescending { it.heardAtMillis })
        _ringing.value = byId.values.any { it.hasEventCode && (it.phase == TeamAlertPhase.NEW || it.phase == TeamAlertPhase.RECEIVED) }
    }
}
