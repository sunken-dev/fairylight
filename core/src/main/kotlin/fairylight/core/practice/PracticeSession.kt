package fairylight.core.practice

import fairylight.core.EventId
import fairylight.core.GuestAlertTracker
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.followNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob

/**
 * A self-contained practice world: the guest phone and one simulated team phone on their
 * own simulated air. It shares nothing with the real mesh, so nothing practised is ever
 * transmitted. [close] stops everything.
 */
class PracticeSession(parent: CoroutineScope, clock: MonotonicClock) : AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)
    private val air = InMemoryAir()

    /** The made-up event practised in: without one no alert goes out. */
    val eventId = EventId(1)

    val guestNode = MeshNode(GUEST, air.radioFor(GUEST), MeshStore(clock), scope)
    val tracker = GuestAlertTracker(clock, PracticeKeys.verifier)

    init {
        // Practising guests may call again and again; the simulated team never throttles them.
        val team = MeshNode(TEAM, air.radioFor(TEAM), MeshStore(clock, ownAlertsPerMinute = Int.MAX_VALUE), scope)
        SimulatedTeamPhone(team, scope)
        air.link(GUEST, TEAM)
        scope.followNode(tracker, guestNode)
    }

    override fun close() {
        job.cancel()
    }

    private companion object {
        val GUEST = PeerId(1)
        val TEAM = PeerId(2)
    }
}
