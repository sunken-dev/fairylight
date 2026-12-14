package fairylight.sunken.dev.team

import fairylight.core.AlertReply
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.ReplyKind
import fairylight.core.TeamPayload
import fairylight.core.WristNumber
import fairylight.core.ZoneId
import fairylight.core.event.TeamCode
import fairylight.core.team.SightingEntry
import fairylight.core.team.SightingLog
import fairylight.core.team.TeamAlertInbox
import fairylight.core.team.TeamCodec
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.HpkeWristOpener
import fairylight.sunken.dev.crypto.TinkReplySigner
import fairylight.sunken.dev.crypto.TinkReplyVerifier
import fairylight.sunken.dev.crypto.TinkTeamCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.random.asKotlinRandom

/**
 * The team side of the mesh for one team code: alerts with their replies, guest texts and
 * resolutions, and sightings. The node never hands a phone its own messages back, so this
 * phone's own actions are applied locally right away.
 */
class TeamSession(
    team: TeamCode,
    private val node: MeshNode,
    parent: CoroutineScope,
    private val clock: MonotonicClock,
    /** This member as the team sees them, e.g. "Kim (they/them)"; null when not set yet. */
    private val reporterName: () -> String?,
    private val random: Random = java.security.SecureRandom().asKotlinRandom(),
) : AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)
    private val eventId = team.event.eventId

    @Volatile private var team = team
    @Volatile private var cipher = TinkTeamCipher(team)
    @Volatile private var signer = TinkReplySigner(team)
    @Volatile private var opener = HpkeWristOpener(team)

    val inbox = TeamAlertInbox(eventId, TinkReplyVerifier(EventKeys.entranceFor(team)), clock)
    val sightings = SightingLog(team.event.identity)

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { node.delivered.collect(::onDelivered) }
    }

    /** Takes over a newer team code version of the same event; open alerts and sightings stay. */
    fun adopt(newer: TeamCode) {
        require(newer.event.eventId == eventId) { "A different event needs a new session" }
        team = newer
        cipher = TinkTeamCipher(newer)
        signer = TinkReplySigner(newer)
        opener = HpkeWristOpener(newer)
    }

    suspend fun imComing(alertId: MessageId) {
        val phase = inbox.phaseOf(alertId) ?: return
        if (phase == fairylight.core.team.TeamAlertPhase.RESOLVED) return
        inbox.markComing(alertId)
        reply(alertId, ReplyKind.COMING)
    }

    suspend fun resolve(alertId: MessageId) {
        val message = TeamMessage.AlertResolved(alertId, myName())
        inbox.onTeamMessage(message)
        send(message)
    }

    /** [who] in the event's guest identity, or null when unknown; false when the report is not valid. */
    suspend fun reportSighting(who: String?, zone: ZoneId): Boolean {
        if (zone.value !in team.event.zones.indices) return false
        val cleaned = who?.let(team.event.identity::limit)?.takeIf { it.isNotEmpty() }
        val message = TeamMessage.Sighting(MessageId(random.nextLong()), cleaned, zone, myName())
        send(message) ?: return false
        sightings.add(SightingEntry(message.id, cleaned, zone, message.reporter, clock.nowMillis()))
        return true
    }

    override fun close() = job.cancel()

    private fun onDelivered(env: Envelope) {
        when (val body = env.body) {
            is GuestAlert -> {
                inbox.onDelivered(env)
                if (inbox.needsReceived(env.id)) confirmLater(env.id)
            }
            is AlertReply -> inbox.onDelivered(env)
            is WristNumber -> if (env.eventId == eventId) {
                opener.open(body.alertId, body.ciphertext)
                    ?.let(team.event.identity::limit)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { inbox.onGuestText(body.alertId, it) }
            }
            is TeamPayload -> if (env.eventId == eventId) {
                cipher.open(body.ciphertext)?.let(TeamCodec::decode)?.let { onTeamMessage(it, env) }
            }
        }
    }

    private fun onTeamMessage(message: TeamMessage, env: Envelope) {
        when (message) {
            is TeamMessage.AlertResolved -> inbox.onTeamMessage(message)
            is TeamMessage.Sighting -> if (message.zone.value in team.event.zones.indices) {
                val who = message.who?.let(team.event.identity::limit)?.takeIf { it.isNotEmpty() }
                // The carried age is not authenticated: a relaying phone could shift the shown time (spec note).
                sightings.add(SightingEntry(message.id, who, message.zone, message.reporter, clock.nowMillis() - env.ageMillis))
            }
        }
    }

    /** Spec: the first team phone confirms. A random pause lets one phone go first; the others then see its reply. */
    private fun confirmLater(alertId: MessageId) {
        scope.launch {
            delay(random.nextLong(0, RECEIVED_JITTER_MILLIS + 1))
            if (inbox.needsReceived(alertId)) reply(alertId, ReplyKind.RECEIVED)
        }
    }

    private suspend fun reply(alertId: MessageId, kind: ReplyKind) {
        val sent = node.send(AlertReply(alertId, kind, signer.sign(alertId, kind)), eventId)
        inbox.onDelivered(sent)
    }

    private suspend fun send(message: TeamMessage): Envelope? {
        val plain = TeamCodec.encodeOrNull(message) ?: return null
        return node.send(TeamPayload(cipher.seal(plain)), eventId)
    }

    private fun myName(): String = reporterName()?.trim()?.takeIf { it.length in 1..TeamMessage.MAX_NAME_LENGTH } ?: FALLBACK_NAME

    private companion object {
        const val RECEIVED_JITTER_MILLIS = 1_500L
        const val FALLBACK_NAME = "Team"
    }
}
