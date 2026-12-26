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
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkViewModelTest {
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

    private val became = mutableListOf<ZoneId>()
    private var saving = true

    private fun TestScope.viewModel(mode: EventMode, session: TeamSession?, wallClock: () -> Long = { 0L }) =
        NetworkViewModel(MutableStateFlow(mode), MutableStateFlow(session), wallClock, becomeBeacon = { zone -> became += zone; saving }, writes = backgroundScope, tickMillis = 30_000)

    @Test
    fun this_phone_becomes_a_beacon_even_when_the_screen_closes_at_once() = runTest(dispatcher) {
        val vm = viewModel(EventMode.Team(team), session(node()))

        vm.serveAsBeacon(zoneIndex = 1)
        vm.viewModelScope.cancel()
        runCurrent()

        assertEquals(listOf(ZoneId(1)), became)
    }

    @Test
    fun a_beacon_that_could_not_be_saved_is_told() = runTest(dispatcher) {
        saving = false
        val vm = viewModel(EventMode.Team(team), session(node()))
        val notices = mutableListOf<NetworkNotice>()
        backgroundScope.launch { vm.notices.collect { notices += it } }

        vm.serveAsBeacon(zoneIndex = 1)
        runCurrent()

        assertEquals(listOf(NetworkNotice.NOT_SWITCHED), notices)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_new_zone_goes_only_to_a_beacon_that_has_reported() = runTest(dispatcher) {
        val vm = viewModel(EventMode.Team(team), session(node()))
        val notices = mutableListOf<NetworkNotice>()
        backgroundScope.launch { vm.notices.collect { notices += it } }

        vm.changeZone(beaconId = 7, zoneIndex = 1)
        runCurrent()

        assertEquals(emptyList<NetworkNotice>(), notices)
        vm.viewModelScope.cancel()
    }

    @Test
    fun the_network_clock_moves_on_while_the_screen_is_watched() = runTest(dispatcher) {
        var wall = 1_000L
        val vm = viewModel(EventMode.Team(team), session(node()), wallClock = { wall })
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        val first = vm.ui.value?.wallNow

        wall = 31_000L
        advanceTimeBy(30_001)

        assertEquals(1_000L, first)
        assertEquals(31_000L, vm.ui.value?.wallNow)
        assertEquals(team.event, vm.ui.value?.event)
        vm.viewModelScope.cancel()
    }


    @Test
    fun the_network_screen_has_nothing_to_show_without_a_team_session() = runTest(dispatcher) {
        val vm = viewModel(EventMode.None, session = null)

        assertNull(vm.ui.value)
        vm.viewModelScope.cancel()
    }

}
