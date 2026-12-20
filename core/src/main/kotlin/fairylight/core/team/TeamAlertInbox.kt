package fairylight.core.team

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
import fairylight.core.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ordered: a later phase wins over an earlier one; a guest's cancel never undoes a resolved alert. */
enum class TeamAlertPhase { NEW, RECEIVED, COMING, CANCELLED, RESOLVED }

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
    /** The guest's phone, for the warmer/colder meter. */
    val origin: PeerId = PeerId(0),
    /** Heard straight from the guest's phone (a send counts as one hop), so this phone is near it. */
    val heardDirectly: Boolean = false,
    /** Sender time of the team message that added [zone]; null when the alert carried its own zone. */
    val zoneAddedAt: Long? = null,
    /** The team member who called for help; null for a guest alert. */
    val teammate: String? = null,
    /** This phone made the call. */
    val mine: Boolean = false,
    /** Who is on the way to a teammate's call. */
    val comingBy: String? = null,
    /** When this phone first heard of the call (monotonic clock); the carried age is not signed, so escalation also waits on this. */
    val arrivedAtMillis: Long = heardAtMillis,
) {
    val open: Boolean get() = phase != TeamAlertPhase.RESOLVED && phase != TeamAlertPhase.CANCELLED

    /** Open, nobody coming yet, trustworthy (event code or a teammate) and not this phone's own call. */
    val rings: Boolean get() = hasEventCode && !mine && (phase == TeamAlertPhase.NEW || phase == TeamAlertPhase.RECEIVED)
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
            is GuestCancel -> if ((env.eventId == null || env.eventId == eventId) && CancelProof.proves(body.alertId, body.secret)) {
                // Anyone can make a valid cancel for a made-up call, so early ones get a small list of their own.
                if (body.alertId in byId) update(body.alertId, Pending(phase = TeamAlertPhase.CANCELLED)) else earlyCancels += body.alertId
            }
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
            is TeamMessage.AlertZone -> update(message.alertId, Pending(zone = message.zone, zoneAt = message.atWall))
            is TeamMessage.Coming -> update(message.callId, Pending(teamComingBy = message.by))
            else -> Unit
        }
    }

    /** A teammate's call (or this phone's own, [mine]); [ageMillis] is how long it travelled. */
    @Synchronized
    fun onTeamCall(call: TeamMessage.TeamCall, origin: PeerId, hops: Int, ageMillis: Long, mine: Boolean) {
        if (call.id in byId) return
        var alert = TeamAlert(
            id = call.id,
            zone = call.zone,
            heardAtMillis = clock.nowMillis() - ageMillis,
            arrivedAtMillis = clock.nowMillis(),
            phase = TeamAlertPhase.NEW,
            comingIsMe = false,
            guest = null,
            hasEventCode = true,
            resolvedBy = null,
            origin = origin,
            heardDirectly = hops <= 1,
            teammate = call.from,
            mine = mine,
        )
        pending.remove(call.id)?.let { alert = it.applyTo(alert) }
        byId[call.id] = alert
        publish()
    }

    @Synchronized
    fun markComing(alertId: MessageId) {
        val current = byId[alertId] ?: return
        if (!current.open) return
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
    fun needsReceived(alertId: MessageId): Boolean = byId[alertId]?.let { it.teammate == null && it.hasEventCode && it.phase == TeamAlertPhase.NEW } == true

    private fun onAlert(env: Envelope, body: GuestAlert) {
        if (env.eventId != null && env.eventId != eventId) return
        if (env.id in byId) return
        var alert = TeamAlert(
            id = env.id,
            // Zone numbers count in the sender's event; without an event code that may not be this one.
            zone = body.zone.takeIf { env.eventId != null },
            heardAtMillis = clock.nowMillis() - env.ageMillis,
            arrivedAtMillis = clock.nowMillis(),
            phase = TeamAlertPhase.NEW,
            comingIsMe = false,
            guest = null,
            hasEventCode = env.eventId != null,
            resolvedBy = null,
            origin = env.origin,
            heardDirectly = env.hops <= 1,
        )
        pending.remove(env.id)?.let { alert = it.applyTo(alert) }
        if (earlyCancels.remove(env.id)) alert = Pending(phase = TeamAlertPhase.CANCELLED).applyTo(alert)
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
        val zoneAt: Long? = null,
        /** "Coming" from a teammate; only counts for a teammate's call, never for a guest alert. */
        val teamComingBy: String? = null,
    ) {
        fun merge(next: Pending): Pending {
            val (z, at) = earlierZone(zone, zoneAt, next.zone, next.zoneAt)
            return Pending(
                guest = guest ?: next.guest,
                phase = listOfNotNull(phase, next.phase).maxOrNull(),
                resolvedBy = resolvedBy ?: next.resolvedBy,
                zone = z,
                zoneAt = at,
                teamComingBy = teamComingBy ?: next.teamComingBy,
            )
        }

        fun applyTo(alert: TeamAlert): TeamAlert {
            val teamComing = teamComingBy?.takeIf { alert.teammate != null }
            // Only a guest can cancel, so a cancel never closes a teammate's call.
            val change = phase?.takeUnless { it == TeamAlertPhase.CANCELLED && alert.teammate != null }
            val newPhase = listOfNotNull(alert.phase, change, teamComing?.let { TeamAlertPhase.COMING }).max()
            return alert.copy(
                guest = alert.guest ?: guest,
                phase = newPhase,
                resolvedBy = alert.resolvedBy ?: resolvedBy,
                comingBy = alert.comingBy ?: teamComing,
            ).let { updated ->
                // The alert's own zone is never replaced; among added zones the earliest wins on every phone.
                if (alert.zone != null && alert.zoneAddedAt == null) {
                    updated
                } else {
                    val (z, at) = earlierZone(alert.zone, alert.zoneAddedAt, zone, zoneAt)
                    updated.copy(zone = z, zoneAddedAt = at)
                }
            }
        }
    }

    private val earlyCancels = object : LinkedHashSet<MessageId>() {
        override fun add(element: MessageId): Boolean = super.add(element).also { if (size > MAX_EARLY_CANCELS) remove(first()) }
    }

    companion object {
        const val MAX_PENDING = 256
        const val MAX_EARLY_CANCELS = 32

        /** Deterministic choice between two added zones: earlier time, then lower zone number. */
        private fun earlierZone(a: ZoneId?, aAt: Long?, b: ZoneId?, bAt: Long?): Pair<ZoneId?, Long?> = when {
            a == null || aAt == null -> b to bAt
            b == null || bAt == null -> a to aAt
            aAt < bAt || (aAt == bAt && a.value <= b.value) -> a to aAt
            else -> b to bAt
        }
        const val MAX_WITHOUT_CODE = 20
    }

    private fun publish() {
        _alerts.value = byId.values.sortedWith(compareBy<TeamAlert> { !it.open }.thenByDescending { it.heardAtMillis })
        _ringing.value = byId.values.any { it.rings }
    }
}
