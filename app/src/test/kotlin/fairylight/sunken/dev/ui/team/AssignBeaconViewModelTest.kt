package fairylight.sunken.dev.ui.team

import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AssignBeaconViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val hour = 3_600_000L
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 10 * hour, 1, listOf("Bar", "Stage")))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.node(): MeshNode {
        val clock = MonotonicClock { testScheduler.currentTime }
        return MeshNode(PeerId(1), InMemoryAir().radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
    }

    private fun TestScope.session(node: MeshNode) = TeamSession(
        team, node, backgroundScope, MonotonicClock { testScheduler.currentTime },
        reporterName = { "Kim" }, fallbackName = { "Team" }, memberId = 11,
    )

    private fun beaconZonesSent(node: MeshNode, session: TeamSession) =
        node.held().mapNotNull { session.readTeam(it.body) }.filterIsInstance<TeamMessage.BeaconZone>().map { it.beaconId to it.zone }

    @Test
    fun the_beacon_assignment_is_sent_even_when_the_screen_is_left_right_away() = runTest(dispatcher) {
        val node = node()
        val session = session(node)
        val sends = CoroutineScope(dispatcher + Job())
        val vm = AssignBeaconViewModel(MutableStateFlow(EventMode.Team(team)), MutableStateFlow(session), sends)

        vm.assign(beacon = 7L, zone = ZoneId(1))
        vm.viewModelScope.cancel()
        runCurrent()

        assertEquals(listOf(7L to ZoneId(1)), beaconZonesSent(node, session))
        sends.cancel()
    }


    @Test
    fun a_sent_beacon_assignment_is_reported_to_the_screen() = runTest(dispatcher) {
        val vm = AssignBeaconViewModel(MutableStateFlow(EventMode.Team(team)), MutableStateFlow(session(node())), backgroundScope)
        val assigned = mutableListOf<Unit>()
        backgroundScope.launch { vm.assigned.collect { assigned += it } }

        vm.assign(beacon = 7L, zone = ZoneId(1))
        runCurrent()

        assertEquals(1, assigned.size)
        vm.viewModelScope.cancel()
    }


    @Test
    fun without_a_team_session_there_is_nothing_to_assign_and_nothing_is_reported() = runTest(dispatcher) {
        val vm = AssignBeaconViewModel(MutableStateFlow(EventMode.None), MutableStateFlow(null), backgroundScope)
        val assigned = mutableListOf<Unit>()
        backgroundScope.launch { vm.assigned.collect { assigned += it } }

        vm.assign(beacon = 7L, zone = ZoneId(1))
        runCurrent()

        assertNull(vm.ui.value)
        assertTrue(assigned.isEmpty())
        vm.viewModelScope.cancel()
    }


    @Test
    fun the_assign_screen_shows_tonights_event() = runTest(dispatcher) {
        val vm = AssignBeaconViewModel(MutableStateFlow(EventMode.Team(team)), MutableStateFlow(session(node())), backgroundScope)

        assertEquals(team.event, vm.ui.value?.event)
        vm.viewModelScope.cancel()
    }

}
