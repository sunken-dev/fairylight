package fairylight.sunken.dev.ui.team

import androidx.lifecycle.viewModelScope
import fairylight.core.BeaconSetupMessage
import fairylight.core.EventId
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.event.Beacon
import fairylight.core.event.BeaconCode
import fairylight.core.event.EventInfo
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.crypto.BeaconKeyring
import fairylight.sunken.dev.crypto.BeaconReporter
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SetUpBeaconViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 36_000_000L, 1, listOf("Bar", "Stage")))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inner class World(val scope: TestScope) {
        val air = InMemoryAir()
        val clock = MonotonicClock { scope.testScheduler.currentTime }
        fun node(id: Int) = MeshNode(PeerId(id), air.radioFor(PeerId(id)), MeshStore(clock), scope.backgroundScope)
        val node = node(1)
        val beaconNode = node(2).also { air.link(PeerId(1), PeerId(2)) }
        val session = TeamSession(
            team, node, scope.backgroundScope, clock,
            reporterName = { "Kim" }, fallbackName = { "Team" }, memberId = 11, wallClock = { 1_000 + scope.testScheduler.currentTime },
        )

        fun viewModel(sends: CoroutineScope = scope.backgroundScope) = SetUpBeaconViewModel(MutableStateFlow(EventMode.Team(team)), MutableStateFlow(session), sends)
            .also { vm -> scope.backgroundScope.launch { vm.ui.collect {} } }

        fun setups(keys: fairylight.core.event.BeaconPrivateKeys): List<Beacon> =
            node.held().mapNotNull { it.body as? BeaconSetupMessage }.mapNotNull { BeaconKeyring.open(it, keys) }

        suspend fun report(beacon: Beacon, atWall: Long = 1_000) {
            val neighbors = TeamMessage.Neighbors(beacon.keys.public.id, atWall, peer = 2, TeamMessage.DeviceRole.ANCHOR, beacon.setup.zone, name = null, othersInRange = 0, heard = emptyList())
            beaconNode.send(BeaconReporter(beacon).report(neighbors, shortLived = true), team.event.eventId)
        }
    }

    @Test
    fun a_scanned_beacon_gets_its_zone_even_when_the_screen_closes_at_once() = runTest(dispatcher) {
        val world = World(this)
        val sends = CoroutineScope(dispatcher + Job())
        val vm = world.viewModel(sends)
        val keys = BeaconKeyring.newKeys()

        vm.pickZone(1)
        vm.scan()
        vm.onScanned(BeaconCode.encode(keys.public))
        vm.viewModelScope.cancel()
        runCurrent()

        assertEquals(listOf("Stage"), world.setups(keys).map { it.setup.zoneName })
        sends.cancel()
    }

    @Test
    fun nothing_is_sent_for_other_codes_and_the_scanner_goes_on() = runTest(dispatcher) {
        val world = World(this)
        val vm = world.viewModel()
        vm.pickZone(1)
        vm.scan()

        vm.onScanned("https://example.org")
        runCurrent()

        assertEquals(SetUpBeaconStep.Scan(wrongCode = true), vm.ui.value?.step)
        assertTrue(world.node.held().none { it.body is BeaconSetupMessage })
    }

    @Test
    fun the_code_for_a_phone_holds_a_whole_beacon_with_new_keys_each_time() = runTest(dispatcher) {
        val vm = World(this).viewModel()
        fun shown() = BeaconCode.decodeSecret((vm.ui.value?.step as SetUpBeaconStep.ShowCode).code)!!

        vm.pickZone(0)
        vm.showCode()
        runCurrent()
        val first = shown()
        assertTrue(vm.back())
        vm.showCode()
        runCurrent()

        assertTrue(BeaconKeyring.isGenuine(first))
        assertEquals("Bar", first.setup.zoneName)
        assertNotEquals(first.keys, shown().keys)
    }

    @Test
    fun a_zone_comes_first_and_stays_picked_on_the_way_back() = runTest(dispatcher) {
        val vm = World(this).viewModel()

        vm.showCode()
        vm.scan()
        runCurrent()
        assertEquals(SetUpBeaconStep.PickZone, vm.ui.value?.step)
        vm.pickZone(1)
        vm.scan()
        val wentBack = vm.back()
        runCurrent()

        assertTrue(wentBack)
        assertEquals(1, vm.ui.value?.zone)
        assertFalse(vm.back())
    }

    @Test
    fun the_beacon_is_running_once_it_reported_from_the_picked_zone() = runTest(dispatcher) {
        val world = World(this)
        val vm = world.viewModel()
        val running = mutableListOf<String>()
        backgroundScope.launch { vm.running.collect { running += it } }
        vm.pickZone(1)
        vm.showCode()
        runCurrent()
        val beacon = BeaconCode.decodeSecret((vm.ui.value?.step as SetUpBeaconStep.ShowCode).code)!!
        val before = running.toList()

        world.report(beacon)
        runCurrent()

        assertEquals(emptyList<String>(), before)
        assertEquals(listOf("Stage"), running)
    }

    @Test
    fun without_a_team_session_there_is_nothing_to_set_up() = runTest(dispatcher) {
        val vm = SetUpBeaconViewModel(MutableStateFlow(EventMode.None), MutableStateFlow(null), backgroundScope)

        assertNull(vm.ui.value)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_beacon_set_up_again_is_running_only_once_it_reports_anew() = runTest(dispatcher) {
        val world = World(this)
        val vm = world.viewModel()
        val running = mutableListOf<String>()
        backgroundScope.launch { vm.running.collect { running += it } }
        val beacon = fairylight.sunken.dev.crypto.TeamBeacons(team).newBeacon(ZoneId(1), atWall = 1_000)
        world.report(beacon, atWall = 1_000)
        runCurrent()

        vm.pickZone(1)
        vm.scan()
        vm.onScanned(BeaconCode.encode(beacon.keys.public))
        runCurrent()
        val fromOldReport = running.toList()
        world.report(beacon, atWall = 1_001)
        runCurrent()

        assertEquals(emptyList<String>(), fromOldReport)
        assertEquals(listOf("Stage"), running)
    }

    @Test
    fun a_code_without_real_keys_is_no_beacons_code() = runTest(dispatcher) {
        val vm = World(this).viewModel()
        vm.pickZone(1)
        vm.scan()

        vm.onScanned(BeaconCode.encode(fairylight.core.event.BeaconKeys(ByteArray(32), ByteArray(32))))
        runCurrent()

        assertEquals(SetUpBeaconStep.Scan(wrongCode = true), vm.ui.value?.step)
    }
}
