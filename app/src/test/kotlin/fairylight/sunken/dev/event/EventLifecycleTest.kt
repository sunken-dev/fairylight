package fairylight.sunken.dev.event

import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.event.Beacon
import fairylight.core.event.EventInfo
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.TeamBeacons
import fairylight.sunken.dev.service.Farewell
import fairylight.sunken.dev.team.BeaconSession
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class EventLifecycleTest {
    private val hour = 3_600_000L
    private val party = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 10 * hour, 1, listOf("Bar")))
    private val otherParty = EventKeys.newEvent(EventInfo(EventId(2), "Other", 0, 10 * hour, 1, listOf("Bar")))

    private class World(scope: TestScope) {
        val clock = MonotonicClock { scope.testScheduler.currentTime }
        val node = MeshNode(PeerId(1), InMemoryAir().radioFor(PeerId(1)), MeshStore(clock), scope.backgroundScope)
        val tracker = GuestAlertTracker(clock, verifier = null)
        val farewell = Farewell(clock::nowMillis)
        val opened = mutableListOf<TeamCode>()
        val beacons = mutableListOf<Beacon>()
        var eventsLeft = 0
        val lifecycle = EventLifecycle(
            node = node,
            tracker = tracker,
            farewell = farewell,
            scope = scope.backgroundScope,
            openSession = { code, _ ->
                opened += code
                TeamSession(code, node, scope.backgroundScope, clock, reporterName = { "Kim" }, fallbackName = { "Team" })
            },
            openBeacon = { beacon -> BeaconSession(beacon, node, scope.backgroundScope, wallClock = clock::nowMillis, onSetup = {}).also { beacons += beacon } },
            onEventLeft = { eventsLeft++ },
        )

        suspend fun holdMessage(eventId: EventId) {
            node.send(GuestAlert(zone = null), eventId = eventId)
        }
    }

    @Test
    fun a_team_phone_runs_a_team_session_until_it_leaves() = runTest {
        val world = World(this)

        world.lifecycle.onMode(EventMode.Team(party))
        val running = world.lifecycle.team.value
        world.lifecycle.onMode(EventMode.None)

        assertNotNull(running)
        assertNull(world.lifecycle.team.value)
    }

    @Test
    fun a_new_team_code_version_keeps_tonights_session() = runTest {
        val world = World(this)
        world.lifecycle.onMode(EventMode.Team(party))
        val running = world.lifecycle.team.value

        world.lifecycle.onMode(EventMode.Team(EventKeys.nextTeamVersion(party)))

        assertSame(running, world.lifecycle.team.value)
        assertEquals(listOf(party), world.opened)
    }

    @Test
    fun switching_to_guest_mode_ends_the_session_but_wipes_nothing() = runTest {
        val world = World(this)
        world.lifecycle.onMode(EventMode.Team(party))
        world.holdMessage(party.event.eventId)

        world.lifecycle.onMode(EventMode.Guest(EventKeys.entranceFor(party), keptTeam = party))

        assertNull(world.lifecycle.team.value)
        assertTrue(world.node.storedCount > 0)
        assertEquals(0, world.eventsLeft)
        assertNotNull("guests verify replies with the event's key", world.lifecycle.replyVerifier)
    }

    @Test
    fun leaving_the_event_wipes_its_messages_its_call_and_its_data() = runTest {
        val world = World(this)
        world.lifecycle.onMode(EventMode.Guest(EventKeys.entranceFor(party)))
        world.holdMessage(party.event.eventId)
        world.tracker.onSent(Envelope(MessageId(7), party.event.eventId, PeerId(1), 0, 0, GuestAlert(null)))

        world.lifecycle.onMode(EventMode.None)

        assertEquals(0, world.node.storedCount)
        assertEquals(GuestPhase.IDLE, world.tracker.state.value.phase)
        assertEquals(1, world.eventsLeft)
        assertNull(world.lifecycle.replyVerifier)
    }

    @Test
    fun a_leaving_team_phone_keeps_the_messages_until_its_goodbye_went_out() = runTest {
        val world = World(this)
        world.lifecycle.onMode(EventMode.Team(party))
        world.holdMessage(party.event.eventId)
        world.farewell.start()

        world.lifecycle.onMode(EventMode.None)
        advanceTimeBy(Farewell.GRACE_MILLIS - 1)
        runCurrent()
        val heldDuringGoodbye = world.node.storedCount
        advanceTimeBy(2)
        runCurrent()

        assertTrue(heldDuringGoodbye > 0)
        assertEquals(0, world.node.storedCount)
    }

    @Test
    fun another_event_joined_during_the_goodbye_wipes_the_old_messages_at_once() = runTest {
        val world = World(this)
        world.lifecycle.onMode(EventMode.Team(party))
        world.holdMessage(party.event.eventId)
        world.farewell.start()
        world.lifecycle.onMode(EventMode.None)

        world.lifecycle.onMode(EventMode.Guest(EventKeys.entranceFor(otherParty)))

        assertEquals(0, world.node.storedCount)
    }

    @Test
    fun becoming_a_beacon_of_the_same_event_wipes_everything_like_leaving_it() = runTest {
        val world = World(this)
        world.lifecycle.onMode(EventMode.Team(party))
        world.holdMessage(party.event.eventId)
        val beacon = TeamBeacons(party).newBeacon(ZoneId(0), atWall = 0)

        world.lifecycle.onMode(EventMode.Beacon(beacon))

        assertNull(world.lifecycle.team.value)
        assertEquals(0, world.node.storedCount)
        assertEquals(1, world.eventsLeft)
        assertEquals(listOf(beacon), world.beacons)
    }

    @Test
    fun a_beacon_with_a_new_zone_goes_on_with_what_it_holds() = runTest {
        val world = World(this)
        val beacons = TeamBeacons(party)
        val beacon = beacons.newBeacon(ZoneId(0), atWall = 0)
        val moved = beacon.copy(setup = beacons.setup(beacon.keys.public, ZoneId(0), atWall = 1))
        world.lifecycle.onMode(EventMode.Beacon(beacon))
        world.holdMessage(party.event.eventId)

        world.lifecycle.onMode(EventMode.Beacon(moved))

        assertEquals(1, world.node.storedCount)
        assertEquals(0, world.eventsLeft)
        assertEquals(listOf(beacon, moved), world.beacons)
    }
}
