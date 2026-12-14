package fairylight.sunken.dev.team

import fairylight.core.GuestAlert
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.WristNumber
import fairylight.core.ZoneId
import fairylight.core.followNode
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.HpkeWristSealer
import fairylight.sunken.dev.crypto.TinkReplyVerifier
import fairylight.sunken.dev.crypto.eventInfo
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class TeamSessionTest {
    private val team = EventKeys.newEvent(eventInfo())
    private val entrance = EventKeys.entranceFor(team)
    private val eventId = team.event.eventId

    private class World(val scope: TestScope) {
        val air = InMemoryAir()
        val clock = MonotonicClock { scope.testScheduler.currentTime }
        fun node(id: Int) = MeshNode(PeerId(id), air.radioFor(PeerId(id)), MeshStore(clock), scope.backgroundScope)
    }

    private fun TestScope.session(world: World, node: MeshNode, name: String, seed: Int = 1) =
        TeamSession(team, node, backgroundScope, world.clock, profile = { TeamProfile(name, ZoneId(0)) }, random = Random(seed))

    @Test
    fun first_team_phone_confirms_receipt_and_coming_reaches_the_guest() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val tracker = GuestAlertTracker(world.clock, TinkReplyVerifier(entrance))
        backgroundScope.followNode(tracker, guestNode)
        val session = session(world, teamNode, "Kim")
        runCurrent()

        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        tracker.onSent(alert)
        runCurrent()
        assertEquals(TeamAlertPhase.NEW, session.inbox.alerts.value.single().phase)
        assertTrue(session.inbox.ringing.value)

        advanceTimeBy(1_600)
        runCurrent()
        assertEquals(GuestPhase.RECEIVED, tracker.state.value.phase)
        assertEquals(TeamAlertPhase.RECEIVED, session.inbox.alerts.value.single().phase)

        session.imComing(alert.id)
        runCurrent()
        assertEquals(GuestPhase.COMING, tracker.state.value.phase)
        assertEquals(false, session.inbox.ringing.value)
    }

    @Test
    fun a_team_phone_that_already_saw_received_does_not_send_another() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val first = world.node(2)
        val second = world.node(3)
        world.air.link(PeerId(1), PeerId(2))
        world.air.link(PeerId(2), PeerId(3))
        session(world, first, "Kim", seed = 1)
        val late = session(world, second, "Sam", seed = 2)
        val atGuest = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { guestNode.delivered.collect { atGuest += it } }
        runCurrent()
        val alert = guestNode.send(GuestAlert(null), eventId)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(TeamAlertPhase.RECEIVED, late.inbox.alerts.value.single { it.id == alert.id }.phase)
        val receipts = atGuest.count { (it.body as? fairylight.core.AlertReply)?.kind == fairylight.core.ReplyKind.RECEIVED }
        assertEquals("exactly one team phone confirms", 1, receipts)
    }

    @Test
    fun sightings_and_resolutions_reach_the_other_team_phone() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim")
        val sam = session(world, b, "Sam")
        runCurrent()

        kim.reportSighting("17", ZoneId(1))
        runCurrent()
        val seen = sam.sightings.entries.value.single()
        assertEquals("17", seen.who)
        assertEquals(ZoneId(1), seen.zone)
        assertEquals("Kim", seen.reporter)
        assertEquals(1, kim.sightings.entries.value.size)
    }

    @Test
    fun resolved_alert_is_closed_on_both_phones_and_guest_text_is_readable() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(1), PeerId(2))
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim")
        val sam = session(world, b, "Sam")
        runCurrent()
        val alert = guestNode.send(GuestAlert(null), eventId)
        guestNode.send(WristNumber(alert.id, HpkeWristSealer(entrance).seal(alert.id, "17")), eventId)
        runCurrent()
        assertEquals("17", sam.inbox.alerts.value.single().guest)

        kim.resolve(alert.id)
        runCurrent()
        assertEquals(TeamAlertPhase.RESOLVED, kim.inbox.alerts.value.single().phase)
        assertEquals(TeamAlertPhase.RESOLVED, sam.inbox.alerts.value.single().phase)
        assertEquals("Kim", sam.inbox.alerts.value.single().resolvedBy)
    }

    @Test
    fun replayed_team_payloads_do_not_add_sightings() = runTest {
        val world = World(this)
        val a = world.node(2)
        val attacker = world.node(4)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(4))
        world.air.link(PeerId(4), PeerId(3))
        val kim = session(world, a, "Kim")
        val sam = session(world, b, "Sam")
        val captured = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { attacker.delivered.collect { captured += it } }
        runCurrent()
        kim.reportSighting("17", ZoneId(1))
        runCurrent()
        val payload = captured.single { it.body is fairylight.core.TeamPayload }
        repeat(5) { attacker.send(payload.body, eventId) }
        runCurrent()
        assertEquals(1, sam.sightings.entries.value.size)
    }

    @Test
    fun relayed_sighting_keeps_its_original_time() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim")
        runCurrent()
        val captured = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { b.delivered.collect { captured += it } }
        kim.reportSighting("17", ZoneId(1))
        runCurrent()
        // A later phone hears the same message after it travelled for ten minutes.
        val c = world.node(5)
        val late = session(world, c, "Lee")
        world.air.link(PeerId(3), PeerId(5))
        runCurrent()
        val aged = captured.single().copy(ageMillis = 600_000)
        world.air.radioFor(PeerId(3)).broadcast(aged)
        runCurrent()
        assertEquals(testScheduler.currentTime - 600_000, late.sightings.entries.value.single().atMillis)
    }

    @Test
    fun a_new_team_code_version_keeps_open_alerts_and_sightings() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val kim = session(world, teamNode, "Kim")
        runCurrent()
        guestNode.send(GuestAlert(null), eventId)
        kim.reportSighting("17", ZoneId(0))
        runCurrent()
        kim.adopt(EventKeys.nextTeamVersion(team))
        assertEquals(1, kim.inbox.alerts.value.size)
        assertTrue(kim.inbox.ringing.value)
        assertEquals(1, kim.sightings.entries.value.size)
    }

    @Test
    fun coming_to_a_resolved_alert_sends_nothing() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val atGuest = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { guestNode.delivered.collect { atGuest += it } }
        val kim = session(world, teamNode, "Kim")
        runCurrent()
        val alert = guestNode.send(GuestAlert(null), eventId)
        runCurrent()
        kim.resolve(alert.id)
        kim.imComing(alert.id)
        runCurrent()
        assertTrue(atGuest.none { (it.body as? fairylight.core.AlertReply)?.kind == fairylight.core.ReplyKind.COMING })
    }

    @Test
    fun sightings_with_invalid_zones_from_other_phones_are_ignored() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim")
        val sam = session(world, b, "Sam")
        runCurrent()
        assertEquals(false, kim.reportSighting("17", ZoneId(9)))
        runCurrent()
        assertTrue(sam.sightings.entries.value.isEmpty())
    }
}
