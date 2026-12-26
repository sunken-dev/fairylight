package fairylight.sunken.dev.ui.team

import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.event.BeaconCode
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.BeaconKeyring
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.TeamBeacons
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.event.RefusalReason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BecomeBeaconViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val hour = 3_600_000L
    private var now = hour
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 10 * hour, 1, listOf("Bar", "Stage")))
    private val beacons = TeamBeacons(team)
    private val events = EventRepository(EventStore(null, null), dispatcher) { now }
    private val air = InMemoryAir()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.node(id: Int) = MeshNode(PeerId(id), air.radioFor(PeerId(id)), MeshStore(MonotonicClock { testScheduler.currentTime }), backgroundScope)

    private fun TestScope.viewModel(node: MeshNode = node(1)) = BecomeBeaconViewModel(events::becomeBeacon, node, wallClock = { now }, writes = backgroundScope)

    private val zoneName get() = (events.mode.value as? EventMode.Beacon)?.beacon?.setup?.zoneName

    @Test
    fun a_team_phones_beacon_code_is_enough_and_saved_even_when_the_page_closes() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onScanned(BeaconCode.encodeSecret(beacons.newBeacon(ZoneId(1), now)))
        runCurrent()

        assertEquals("Stage", zoneName)
        vm.viewModelScope.cancel()
    }

    @Test
    fun the_team_code_asks_for_the_zone_and_is_not_kept() = runTest(dispatcher) {
        val vm = viewModel()

        vm.onScanned(CodeFormat.encodeTeam(team))
        assertEquals(BecomeBeaconUi.PickZone("Party", listOf("Bar", "Stage")), vm.ui.value)
        runCurrent()
        val beforeZone = events.mode.value
        vm.pickZone(0)
        vm.confirmZone()
        runCurrent()

        assertEquals(EventMode.None, beforeZone)
        assertEquals("Bar", zoneName)
        assertFalse(events.switchToTeam())
        vm.viewModelScope.cancel()
    }

    @Test
    fun other_codes_say_why_they_do_not_fit() = runTest(dispatcher) {
        val vm = viewModel()
        fun problemOf(code: String): BeaconProblem? {
            vm.onScanned(code)
            runCurrent()
            return vm.ui.value.problem
        }

        assertEquals(BeaconProblem.GuestCode, problemOf(CodeFormat.encodeEntrance(EventKeys.entranceFor(team))))
        assertEquals(BeaconProblem.OtherBeacon, problemOf(BeaconCode.encode(BeaconKeyring.newKeys().public)))
        assertEquals(BeaconProblem.Refused(RefusalReason.INVALID_CODE), problemOf("hello"))
        val setup = BeaconCode.encodeSecret(beacons.newBeacon(ZoneId(1), now))
        now = 11 * hour
        assertEquals(BeaconProblem.Refused(RefusalReason.EXPIRED), problemOf(setup))
        assertEquals(BeaconProblem.Refused(RefusalReason.EXPIRED), problemOf(CodeFormat.encodeTeam(team)))
        assertEquals(EventMode.None, events.mode.value)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_team_phone_that_scanned_this_phones_code_sets_it_up_by_radio() = runTest(dispatcher) {
        val teamPhone = node(2)
        air.link(PeerId(1), PeerId(2))
        val vm = viewModel()
        runCurrent()
        vm.showCode()
        val keys = BeaconCode.decode((vm.ui.value as BecomeBeaconUi.ShowCode).code)!!

        teamPhone.send(beacons.setupMessage(BeaconKeyring.newKeys().public, ZoneId(0), now), team.event.eventId)
        runCurrent()
        val afterOthersSetup = events.mode.value
        teamPhone.send(beacons.setupMessage(keys, ZoneId(1), now), team.event.eventId)
        runCurrent()

        assertEquals(EventMode.None, afterOthersSetup)
        assertEquals("Stage", zoneName)
        vm.viewModelScope.cancel()
    }

    @Test
    fun this_phones_code_stays_the_same_while_the_page_is_open() = runTest(dispatcher) {
        val vm = viewModel()
        vm.showCode()
        val first = vm.ui.value

        assertTrue(vm.back())
        vm.showCode()

        assertEquals(first, vm.ui.value)
        assertTrue(vm.back())
        assertFalse(vm.back())
        vm.viewModelScope.cancel()
    }
}
