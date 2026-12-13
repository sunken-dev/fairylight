package fairylight.core.practice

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

    val guestNode = MeshNode(GUEST, air.radioFor(GUEST), MeshStore(clock), scope)
    val tracker = GuestAlertTracker(clock, PracticeKeys.verifier)

    init {
        val team = MeshNode(TEAM, air.radioFor(TEAM), MeshStore(clock), scope)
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
