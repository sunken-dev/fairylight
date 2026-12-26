package fairylight.sunken.dev.team

import fairylight.core.AlertReply
import fairylight.core.BeaconReport
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.TeamHeartbeat
import fairylight.core.TeamPayload
import fairylight.core.ZoneId
import fairylight.core.event.Beacon
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.crypto.BeaconKeyring
import fairylight.sunken.dev.crypto.BeaconReporter
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.TeamBeacons
import fairylight.sunken.dev.crypto.eventInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** A beacon and team phones of its event, linked by a simulated radio. */
@OptIn(ExperimentalCoroutinesApi::class)
class BeaconSessionTest {
    private val team = EventKeys.newEvent(eventInfo())
    private val eventId = team.event.eventId
    private val beacon = TeamBeacons(team).newBeacon(ZoneId(1), atWall = WALL_START)

    private class World(val scope: TestScope) {
        val air = InMemoryAir()
        val clock = MonotonicClock { scope.testScheduler.currentTime }
        fun node(id: Int) = MeshNode(PeerId(id), air.radioFor(PeerId(id)), MeshStore(clock), scope.backgroundScope)
        fun wall() = WALL_START + scope.testScheduler.currentTime
        fun heardBy(node: MeshNode) = mutableListOf<Envelope>().also { heard -> scope.backgroundScope.launch { node.delivered.collect { heard += it } } }
    }

    private fun TestScope.kim(world: World, node: MeshNode, code: TeamCode = team, neighbours: Map<PeerId, Int> = emptyMap()) =
        TeamSession(code, node, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1, wallClock = world::wall, neighbours = { neighbours })

    private fun TestScope.beaconOn(world: World, node: MeshNode, beacon: Beacon = this@BeaconSessionTest.beacon, setups: MutableList<Beacon> = mutableListOf(), neighbours: Map<PeerId, Int> = emptyMap(), beaconsHeard: Set<PeerId> = emptySet()) =
        BeaconSession(beacon, node, backgroundScope, random = Random(2), wallClock = world::wall, neighbours = { neighbours }, beaconsHeard = { beaconsHeard }, battery = { BatteryLevel(64, charging = true) }, onSetup = { setups += it })

    @Test
    fun the_team_sees_where_a_beacon_stands_whom_it_hears_and_its_battery_but_no_guest() = runTest {
        val world = World(this)
        val member = world.node(2)
        val anchor = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = kim(world, member)
        beaconOn(world, anchor, neighbours = mapOf(PeerId(2) to -58, PeerId(77) to -80))

        advanceTimeBy(2 * 60_000)
        runCurrent()

        val seen = kim.network.devices.value.single { it.role == TeamMessage.DeviceRole.ANCHOR }
        assertEquals(beacon.keys.public.id, seen.member)
        assertEquals(ZoneId(1), seen.zone)
        assertEquals(64, seen.battery)
        assertEquals(listOf(1L), seen.heard.map { it.member })
        assertEquals("the guest phone is only counted", 1, seen.othersInRange)
    }

    @Test
    fun a_beacon_adds_its_zone_to_an_alert_without_one_and_sends_nothing_a_member_would() = runTest {
        val world = World(this)
        val guest = world.node(1)
        val anchor = world.node(2)
        val member = world.node(3)
        world.air.link(PeerId(1), PeerId(2))
        world.air.link(PeerId(2), PeerId(3))
        val atGuest = world.heardBy(guest)
        beaconOn(world, anchor)
        val kim = kim(world, member)
        runCurrent()

        val alert = guest.send(GuestAlert(null), eventId)
        val placed = guest.send(GuestAlert(ZoneId(0)), eventId)
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(ZoneId(1), kim.inbox.alerts.value.single { it.id == alert.id }.zone)
        assertEquals("a picked zone stays", ZoneId(0), kim.inbox.alerts.value.single { it.id == placed.id }.zone)
        val fromBeacon = atGuest.filter { it.origin == PeerId(2) }.map { it.body }
        assertTrue("reports: $fromBeacon", fromBeacon.isNotEmpty() && fromBeacon.all { it is BeaconReport })
        assertTrue(atGuest.filter { it.origin == PeerId(3) }.any { it.body is AlertReply })
    }

    @Test
    fun a_beacon_leaves_alerts_of_other_events_and_from_far_away_alone() = runTest {
        val world = World(this)
        val node = world.node(2)
        val neighbour = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val heard = world.heardBy(neighbour)
        beaconOn(world, node)
        runCurrent()

        neighbour.send(GuestAlert(null), fairylight.core.EventId(999))
        world.air.link(PeerId(3), PeerId(4))
        world.node(4).send(GuestAlert(null), eventId)
        advanceTimeBy(5_000)
        runCurrent()

        assertTrue(heard.none { (it.body as? BeaconReport)?.shortLived == false })
    }

    @Test
    fun the_team_sets_up_a_new_beacon_by_radio_from_its_printed_code() = runTest {
        val world = World(this)
        val kim = kim(world, world.node(2))
        val newBeacon = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val heard = world.heardBy(newBeacon)
        val keys = BeaconKeyring.newKeys()
        runCurrent()

        val sent = kim.setUpBeacon(keys.public, ZoneId(1))
        runCurrent()

        assertTrue(sent)
        val opened = heard.firstNotNullOf { env -> (env.body as? fairylight.core.BeaconSetupMessage)?.let { BeaconKeyring.open(it, keys) } }
        assertEquals("Main room", opened.setup.zoneName)
        assertFalse("no such zone", kim.setUpBeacon(keys.public, ZoneId(42)))
    }

    @Test
    fun a_team_phone_moves_a_beacon_it_has_heard_to_another_zone() = runTest {
        val world = World(this)
        val kim = kim(world, world.node(2))
        world.air.link(PeerId(2), PeerId(3))
        val setups = mutableListOf<Beacon>()
        beaconOn(world, world.node(3), setups = setups)
        runCurrent()
        val before = kim.changeBeaconZone(beacon.keys.public.id, ZoneId(0))
        advanceTimeBy(20_000)

        val after = kim.changeBeaconZone(beacon.keys.public.id, ZoneId(0))
        runCurrent()

        assertFalse("not heard yet", before)
        assertTrue(after)
        assertEquals(listOf("Bar"), setups.map { it.setup.zoneName })
        assertEquals(beacon.keys, setups.single().keys)
    }

    @Test
    fun two_zones_given_within_the_same_moment_both_reach_the_beacon_in_order() = runTest {
        val world = World(this)
        val kim = kim(world, world.node(2))
        world.air.link(PeerId(2), PeerId(3))
        val setups = mutableListOf<Beacon>()
        beaconOn(world, world.node(3), setups = setups)
        runCurrent()
        advanceTimeBy(1_000)

        kim.setUpBeacon(beacon.keys.public, ZoneId(0))
        kim.setUpBeacon(beacon.keys.public, ZoneId(1))
        runCurrent()

        assertEquals(listOf("Bar", "Main room"), setups.map { it.setup.zoneName })
    }

    @Test
    fun a_beacon_ignores_older_setups_other_beacons_setups_and_other_events() = runTest {
        val world = World(this)
        val sender = world.node(2)
        world.air.link(PeerId(2), PeerId(3))
        val setups = mutableListOf<Beacon>()
        beaconOn(world, world.node(3), setups = setups)
        val beacons = TeamBeacons(team)
        runCurrent()
        advanceTimeBy(1_000)

        sender.send(beacons.setupMessage(beacon.keys.public, ZoneId(0), atWall = WALL_START - 1), eventId)
        sender.send(beacons.setupMessage(BeaconKeyring.newKeys().public, ZoneId(0), atWall = world.wall()), eventId)
        sender.send(TeamBeacons(EventKeys.newEvent(eventInfo())).setupMessage(beacon.keys.public, ZoneId(0), atWall = world.wall()), eventId)
        sender.send(beacons.setupMessage(beacon.keys.public, ZoneId(0), atWall = world.wall() + 60 * 60_000), eventId)
        runCurrent()

        assertEquals(emptyList<Beacon>(), setups)
    }

    @Test
    fun the_team_ignores_reports_in_another_beacons_name_or_from_the_wrong_kind_of_message() = runTest {
        val world = World(this)
        val kim = kim(world, world.node(2))
        val sender = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val guest = world.node(4)
        world.air.link(PeerId(4), PeerId(2))
        val reporter = BeaconReporter(beacon)
        runCurrent()
        val alert = guest.send(GuestAlert(null), eventId)
        fun neighbors(member: Long, role: TeamMessage.DeviceRole) =
            TeamMessage.Neighbors(member, WALL_START, peer = 3, role = role, zone = ZoneId(1), name = "Mallory", othersInRange = 0, heard = emptyList())

        sender.send(reporter.report(neighbors(member = 5, TeamMessage.DeviceRole.ANCHOR), shortLived = true), eventId)
        sender.send(reporter.report(neighbors(beacon.keys.public.id, TeamMessage.DeviceRole.TEAM), shortLived = true), eventId)
        sender.send(reporter.report(TeamMessage.AlertResolved(alert.id, WALL_START, by = "Mallory"), shortLived = false), eventId)
        sender.send(reporter.report(TeamMessage.AlertZone(alert.id, WALL_START, ZoneId(20)), shortLived = false), eventId)
        runCurrent()

        assertTrue(kim.network.devices.value.none { it.peer == 3 })
        val shown = kim.inbox.alerts.value.single { it.id == alert.id }
        assertTrue(shown.open)
        assertEquals(null, shown.zone)
    }

    @Test
    fun a_beacon_never_sends_team_messages() = runTest {
        val world = World(this)
        val neighbour = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val heard = world.heardBy(neighbour)
        beaconOn(world, world.node(2))

        advanceTimeBy(30 * 60_000)
        runCurrent()

        assertTrue(heard.isNotEmpty())
        assertTrue(heard.none { it.body is TeamPayload || it.body is TeamHeartbeat })
    }

    private companion object {
        /** Inside the fixture event's validity (eventInfo(): created 1 000, expires 2 000; an hour of slack). */
        const val WALL_START = 1_500L
    }

    @Test
    fun a_crowd_of_guests_never_hides_another_beacon() = runTest {
        val world = World(this)
        val member = world.node(2)
        val anchor = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = kim(world, member)
        runCurrent()
        val other = TeamBeacons(team).newBeacon(ZoneId(0), world.wall())
        val otherReport = TeamMessage.Neighbors(other.keys.public.id, world.wall(), peer = 500, TeamMessage.DeviceRole.ANCHOR, ZoneId(0), name = null, othersInRange = 0, heard = emptyList())
        anchor.send(BeaconReporter(other).report(otherReport, shortLived = true), team.event.eventId)
        val crowd = (100..160).associate { PeerId(it) to -40 }

        beaconOn(world, anchor, neighbours = crowd + (PeerId(500) to -85), beaconsHeard = setOf(PeerId(500)))
        advanceTimeBy(2 * 60_000)
        runCurrent()

        val seen = kim.network.devices.value.single { it.member == beacon.keys.public.id }
        assertEquals(listOf(other.keys.public.id), seen.heard.map { it.member })
        assertEquals(crowd.size, seen.othersInRange)
    }
}
