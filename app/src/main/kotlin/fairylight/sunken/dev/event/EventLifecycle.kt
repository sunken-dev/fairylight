package fairylight.sunken.dev.event

import fairylight.core.EventId
import fairylight.core.GuestAlertTracker
import fairylight.core.MeshNode
import fairylight.core.ReplyVerifier
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.crypto.TinkReplyVerifier
import fairylight.sunken.dev.service.Farewell
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What follows when the phone's event or role changes, fed every [EventMode] in order: a team
 * phone runs a [TeamSession], the guest's call is checked with the event's key, and everything of
 * an event that was left is wiped (spec: Data lifetime). A leaving team phone's goodbye
 * ([Farewell]) keeps the old messages until it went out, unless another event is joined first.
 */
class EventLifecycle(
    private val node: MeshNode,
    private val tracker: GuestAlertTracker,
    private val farewell: Farewell,
    private val scope: CoroutineScope,
    private val openSession: (TeamCode) -> TeamSession,
    /** Wipes what is stored for the event just left, besides its messages and call. */
    private val onEventLeft: () -> Unit,
) {
    private val _team = MutableStateFlow<TeamSession?>(null)

    /** The team side of the mesh while this phone is a team phone; null otherwise. */
    val team: StateFlow<TeamSession?> = _team.asStateFlow()

    /** Checks replies signed with tonight's event key; null without an event code. */
    @Volatile var replyVerifier: ReplyVerifier? = null
        private set

    private var previousEvent: EventId? = null
    private var currentTeam: TeamCode? = null
    private var forgetLater: Job? = null

    @Synchronized
    fun onMode(mode: EventMode) {
        followTeam((mode as? EventMode.Team)?.team)
        replyVerifier = verifierFor(mode)
        tracker.useVerifier(replyVerifier)
        val currentEvent = mode.event?.eventId
        if (previousEvent != null && currentEvent != previousEvent) {
            // An open alert belongs to its event: leaving, wiping or replacing the event ends it too.
            tracker.reset()
            forgetMessages()
            onEventLeft()
        } else if (currentEvent != null && forgetLater?.isActive == true) {
            // Another event joined during the goodbye: the old messages go before the new ones come.
            forgetLater?.cancel()
            forgetLater = null
            node.forgetAll()
        }
        previousEvent = currentEvent
    }

    private fun followTeam(teamCode: TeamCode?) {
        if (teamCode == currentTeam) return
        val running = _team.value
        if (teamCode != null && running != null && teamCode.event.eventId == currentTeam?.event?.eventId) {
            // A new team code version of the same event: keep tonight's alerts and sightings.
            running.adopt(teamCode)
        } else {
            running?.close()
            _team.value = teamCode?.let(openSession)
        }
        currentTeam = teamCode
    }

    /** Received and relayed messages go, after a leaving team phone's goodbye, which is one of them. */
    private fun forgetMessages() {
        forgetLater?.cancel()
        val wait = farewell.remainingMillis()
        forgetLater = if (wait == 0L) {
            node.forgetAll()
            null
        } else {
            scope.launch {
                delay(wait)
                node.forgetAll()
            }
        }
    }

    private fun verifierFor(mode: EventMode): ReplyVerifier? = when (mode) {
        EventMode.None -> null
        is EventMode.Guest -> TinkReplyVerifier(mode.entrance)
        is EventMode.Team -> TinkReplyVerifier(mode.entrance)
    }
}
