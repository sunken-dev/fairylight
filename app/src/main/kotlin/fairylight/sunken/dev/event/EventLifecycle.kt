package fairylight.sunken.dev.event

import fairylight.core.EventId
import fairylight.core.GuestAlertTracker
import fairylight.core.MeshNode
import fairylight.core.event.Beacon
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.crypto.TinkReplyVerifier
import fairylight.sunken.dev.service.Farewell
import fairylight.sunken.dev.team.BeaconSession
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
 * phone runs a [TeamSession], a beacon a [BeaconSession], the guest's call is checked with the event's key, and everything of
 * an event that was left is wiped (spec: Data lifetime), also when this phone stays as its beacon. A leaving team phone's goodbye
 * ([Farewell]) keeps the old messages until it went out, unless another event is joined first.
 */
class EventLifecycle(
    private val node: MeshNode,
    private val tracker: GuestAlertTracker,
    private val farewell: Farewell,
    private val scope: CoroutineScope,
    /** Also told the code this one replaced while the phone was in guest mode, if any. */
    private val openSession: (code: TeamCode, replaced: TeamCode?) -> TeamSession,
    private val openBeacon: (Beacon) -> BeaconSession,
    /** Wipes what is stored for the event just left, besides its messages and call. */
    private val onEventLeft: () -> Unit,
) {
    private val _team = MutableStateFlow<TeamSession?>(null)

    /** The team side of the mesh while this phone is a team phone; null otherwise. */
    val team: StateFlow<TeamSession?> = _team.asStateFlow()

    /** Checks replies signed with tonight's event key; null without an event code. */
    @Volatile var replyVerifier: TinkReplyVerifier? = null
        private set

    private var previous: Place? = null
    private var beaconSession: BeaconSession? = null
    private var currentBeacon: Beacon? = null
    private var currentTeam: TeamCode? = null

    /** The team code kept in guest mode; null in every other mode. */
    private var keptTeam: TeamCode? = null
    private var forgetLater: Job? = null

    @Synchronized
    fun onMode(mode: EventMode) {
        followTeam((mode as? EventMode.Team)?.team)
        keptTeam = (mode as? EventMode.Guest)?.keptTeam
        followBeacon((mode as? EventMode.Beacon)?.beacon)
        replyVerifier = verifierFor(mode)
        tracker.useVerifier(replyVerifier)
        val current = mode.event?.let { Place(it.eventId, asBeacon = mode is EventMode.Beacon) }
        if (previous != null && current != previous) {
            // An open alert belongs to its event: leaving, wiping or replacing the event ends it too.
            tracker.reset()
            forgetMessages()
            onEventLeft()
        } else if (current != null && forgetLater?.isActive == true) {
            // Another event joined during the goodbye: the old messages go before the new ones come.
            forgetLater?.cancel()
            forgetLater = null
            node.forgetAll()
        }
        previous = current
    }

    /** A new zone is a new setup: the session starts again and tells the team right away. */
    private fun followBeacon(beacon: Beacon?) {
        if (beacon == currentBeacon) return
        beaconSession?.close()
        beaconSession = beacon?.let(openBeacon)
        currentBeacon = beacon
    }

    private fun followTeam(teamCode: TeamCode?) {
        if (teamCode == currentTeam) return
        val running = _team.value
        if (teamCode != null && running != null && teamCode.event.eventId == currentTeam?.event?.eventId) {
            // A new team code version of the same event: keep tonight's alerts and sightings.
            running.adopt(teamCode)
        } else {
            running?.close()
            _team.value = teamCode?.let { code -> openSession(code, keptTeam?.takeIf { it.event.eventId == code.event.eventId && it != code }) }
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

    private fun verifierFor(mode: EventMode): TinkReplyVerifier? = when (mode) {
        EventMode.None -> null
        is EventMode.Guest -> TinkReplyVerifier(mode.entrance)
        is EventMode.Team -> TinkReplyVerifier(mode.entrance)
        // A beacon calls nobody, so no reply is for it.
        is EventMode.Beacon -> null
    }

    /** What this phone is part of; a beacon shares nothing with the phone it was before. */
    private data class Place(val event: EventId, val asBeacon: Boolean)
}
