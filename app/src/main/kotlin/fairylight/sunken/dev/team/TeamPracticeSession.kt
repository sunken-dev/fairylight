package fairylight.sunken.dev.team

import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.crypto.EventKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TeamTutorialStep { WAIT_FOR_ALERT, TAP_COMING, REPORT_SIGHTING, DONE }

/**
 * Team practice on simulated air: its own practice event, a simulated guest phone that calls
 * after a moment, and a real TeamSession for this phone. It has no link to the real mesh, so
 * nothing from practice can be transmitted.
 */
class TeamPracticeSession(
    parent: CoroutineScope,
    clock: MonotonicClock,
    /** Name and zones of the practice event, in the phone's language. */
    eventName: String,
    zones: List<String>,
    /** What this phone goes by in practice, in the phone's language. */
    fallbackName: String,
    /** The name this phone uses for reports; [fallbackName] while it has none. */
    reporterName: () -> String? = { null },
    wallClock: () -> Long = System::currentTimeMillis,
) : AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)
    private val air = InMemoryAir()
    private val guest = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), scope)
    private val teamNode = MeshNode(PeerId(2), air.radioFor(PeerId(2)), MeshStore(clock), scope)

    val team = EventKeys.newEvent(
        EventInfo(
            eventId = EventId(PRACTICE_EVENT),
            name = eventName,
            createdAtMillis = wallClock() - 60_000,
            expiresAtMillis = wallClock() + 6 * 3_600_000L,
            version = 1,
            zones = zones,
            // Nothing is sent in practice, so there is no message to guests to write.
            publicAlerts = false,
        ),
    )
    val session = TeamSession(team, teamNode, scope, clock, reporterName = reporterName, fallbackName = { fallbackName }, wallClock = wallClock)

    val step: StateFlow<TeamTutorialStep> = combine(session.inbox.alerts, session.sightings.entries) { alerts, sightings ->
        val alert = alerts.firstOrNull()
        when {
            alert == null -> TeamTutorialStep.WAIT_FOR_ALERT
            alert.phase != TeamAlertPhase.COMING && alert.phase != TeamAlertPhase.RESOLVED -> TeamTutorialStep.TAP_COMING
            sightings.isEmpty() -> TeamTutorialStep.REPORT_SIGHTING
            else -> TeamTutorialStep.DONE
        }
    }.stateIn(scope, SharingStarted.Eagerly, TeamTutorialStep.WAIT_FOR_ALERT)

    init {
        air.link(PeerId(1), PeerId(2))
        scope.launch {
            delay(ALERT_AFTER_MILLIS)
            guest.send(GuestAlert(ZoneId(1)), team.event.eventId)
        }
    }

    override fun close() {
        session.close()
        job.cancel()
    }

    companion object {
        const val ALERT_AFTER_MILLIS = 3_000L
        private const val PRACTICE_EVENT = 0x7EA
    }
}
