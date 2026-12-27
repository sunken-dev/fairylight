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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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

    private fun TestScope.session(world: World, node: MeshNode, name: String, seed: Int = 1, code: fairylight.core.event.TeamCode = team) =
        TeamSession(code, node, backgroundScope, world.clock, reporterName = { name }, fallbackName = { "Team" }, random = Random(seed), memberId = seed.toLong(), wallClock = { wallStart + testScheduler.currentTime })

    /** Inside the fixture event's validity (eventInfo(): created 1 000, expires 2 000). */
    private val wallStart = 1_500L

    private fun TestScope.ringPlansOf(session: TeamSession, now: () -> Long = { testScheduler.currentTime }): MutableList<RingPlan?> {
        val plans = mutableListOf<RingPlan?>()
        backgroundScope.launch { ringPlans(session.inbox.alerts, session.busy, session.quiet, now).collect { plans += it } }
        return plans
    }

    @Test
    fun a_muted_alert_rings_again_after_a_minute_while_nobody_is_coming() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val session = session(world, world.node(2), "Kim")
        val plans = ringPlansOf(session)
        runCurrent()
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()
        assertEquals(alert.id, plans.last()?.alert?.id)

        session.mute(alert.id)
        runCurrent()
        val whileMuted = plans.last()
        advanceTimeBy(MUTE_MILLIS - 1)
        runCurrent()
        val justBefore = plans.last()
        advanceTimeBy(1)
        runCurrent()

        assertEquals(null, whileMuted)
        assertEquals(null, justBefore)
        assertEquals(alert.id, plans.last()?.alert?.id)
        assertEquals(emptySet<fairylight.core.MessageId>(), session.muted.value.keys)
    }

    @Test
    fun a_muted_alert_stays_quiet_after_the_minute_once_someone_is_coming_or_it_is_resolved() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        world.air.link(PeerId(1), PeerId(3))
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, world.node(2), "Kim", seed = 1)
        val sam = session(world, world.node(3), "Sam", seed = 2)
        val plans = ringPlansOf(kim)
        runCurrent()
        val coming = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        val resolved = guestNode.send(GuestAlert(ZoneId(0)), eventId)
        runCurrent()

        kim.mute(coming.id)
        kim.mute(resolved.id)
        sam.imComing(coming.id)
        sam.resolve(resolved.id)
        runCurrent()
        advanceTimeBy(MUTE_MILLIS)
        runCurrent()

        assertEquals(TeamAlertPhase.COMING, kim.inbox.alerts.value.first { it.id == coming.id }.phase)
        assertEquals(TeamAlertPhase.RESOLVED, kim.inbox.alerts.value.first { it.id == resolved.id }.phase)
        assertEquals(emptySet<fairylight.core.MessageId>(), kim.muted.value.keys)
        assertEquals(null, plans.last())
    }

    @Test
    fun a_new_alert_rings_as_usual_while_another_is_muted() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val session = session(world, world.node(2), "Kim")
        val plans = ringPlansOf(session)
        runCurrent()
        val first = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()
        session.mute(first.id)
        runCurrent()

        advanceTimeBy(10_000)
        val second = guestNode.send(GuestAlert(ZoneId(0)), eventId)
        runCurrent()

        assertEquals(second.id, plans.last()?.alert?.id)
        assertEquals(setOf(first.id), session.muted.value.keys)
    }

    @Test
    fun a_mute_lasts_its_whole_minute_while_nobody_is_coming() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val session = session(world, world.node(2), "Kim")
        runCurrent()
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()
        session.mute(alert.id)

        advanceTimeBy(MUTE_MILLIS - 1)
        runCurrent()
        val mutedJustBefore = session.muted.value.keys
        advanceTimeBy(1)
        runCurrent()

        assertEquals(setOf(alert.id), mutedJustBefore)
        assertEquals(emptySet<fairylight.core.MessageId>(), session.muted.value.keys)
    }

    @Test
    fun muting_again_while_muted_keeps_the_first_minute() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val session = session(world, world.node(2), "Kim")
        runCurrent()
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()
        session.mute(alert.id)
        advanceTimeBy(30_000)
        session.mute(alert.id)
        advanceTimeBy(MUTE_MILLIS - 30_000)
        runCurrent()

        assertEquals(emptySet<fairylight.core.MessageId>(), session.muted.value.keys)
    }

    /** Wake locks taken by a session: their timeouts, and how many are still held. */
    private class Locks {
        val timeouts = mutableListOf<Long>()
        var held = 0
        fun take(timeout: Long): AutoCloseable {
            timeouts += timeout
            held++
            var open = true
            return AutoCloseable { if (open) { open = false; held-- } }
        }
    }

    private fun TestScope.mutingSession(world: World, locks: Locks, seed: Int = 1, name: String = "Kim") =
        TeamSession(team, world.node(1 + seed), backgroundScope, world.clock, reporterName = { name }, fallbackName = { "Team" }, random = Random(seed), memberId = seed.toLong(),
            wallClock = { wallStart + testScheduler.currentTime }, keepAwake = locks::take)

    @Test
    fun the_phone_stays_awake_while_muted_and_lets_go_when_it_rings_again() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val locks = Locks()
        val session = mutingSession(world, locks)
        runCurrent()
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()

        session.mute(alert.id)
        runCurrent()
        val heldWhileMuted = locks.held
        advanceTimeBy(MUTE_MILLIS)
        runCurrent()

        assertEquals(1, heldWhileMuted)
        assertTrue("the lock times out on its own a little after the minute", locks.timeouts.single() in MUTE_MILLIS..MUTE_MILLIS + 10_000)
        assertEquals(0, locks.held)
    }

    @Test
    fun a_mute_ends_at_once_and_lets_the_phone_sleep_when_someone_is_coming() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        world.air.link(PeerId(1), PeerId(3))
        world.air.link(PeerId(2), PeerId(3))
        val locks = Locks()
        val kim = mutingSession(world, locks, seed = 1)
        val sam = session(world, world.node(3), "Sam", seed = 2)
        runCurrent()
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()
        kim.mute(alert.id)
        runCurrent()

        sam.imComing(alert.id)
        runCurrent()

        assertEquals(0, locks.held)
        assertEquals(emptySet<fairylight.core.MessageId>(), kim.muted.value.keys)
    }

    @Test
    fun closing_the_session_lets_the_phone_sleep() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val locks = Locks()
        val session = mutingSession(world, locks)
        runCurrent()
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()
        session.mute(alert.id)
        runCurrent()

        session.close()
        runCurrent()

        assertEquals(0, locks.held)
    }

    @Test
    fun ending_the_scope_the_session_runs_in_lets_the_phone_sleep() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val locks = Locks()
        val sessionScope = kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + kotlinx.coroutines.Job(backgroundScope.coroutineContext[kotlinx.coroutines.Job]))
        val session = TeamSession(team, world.node(2), sessionScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, keepAwake = locks::take)
        runCurrent()
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()
        session.mute(alert.id)
        runCurrent()
        val heldWhileMuted = locks.held

        sessionScope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
        runCurrent()

        assertEquals(1, heldWhileMuted)
        assertEquals(0, locks.held)
    }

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
    fun each_resolution_is_handed_on_to_be_kept() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val kept = mutableListOf<fairylight.core.team.TeamMessage.AlertResolved>()
        val session = TeamSession(team, teamNode, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, onResolved = { kept += it })
        runCurrent()
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()

        session.resolve(alert.id)
        runCurrent()

        assertEquals(listOf(alert.id to "Kim"), kept.map { it.alertId to it.by })
    }

    @Test
    fun a_call_resolved_before_a_restart_never_rings_again_when_it_comes_back() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        runCurrent()
        // The guest's phone still offers its call; this phone's store is new after the restart.
        val alert = guestNode.send(GuestAlert(ZoneId(1)), eventId)
        runCurrent()
        val kept = fairylight.core.team.TeamMessage.AlertResolved(alert.id, wallStart, by = "Kim")
        val relayStopped = mutableListOf<fairylight.core.MessageId>()

        val session = TeamSession(team, teamNode, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, resolvedBefore = listOf(kept), onResolved = { relayStopped += it.alertId })
        runCurrent()

        assertEquals(TeamAlertPhase.RESOLVED, session.inbox.alerts.value.single().phase)
        assertEquals(false, session.inbox.ringing.value)
        assertEquals(listOf(alert.id), relayStopped)
    }

    @Test
    fun every_chat_message_applied_here_is_handed_on_to_be_kept() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val keptByKim = mutableListOf<fairylight.core.team.TeamMessage>()
        val keptBySam = mutableListOf<fairylight.core.team.TeamMessage>()
        val kim = TeamSession(team, a, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, onChat = { keptByKim += it })
        val sam = TeamSession(team, b, backgroundScope, world.clock, reporterName = { "Sam" }, fallbackName = { "Team" }, random = Random(2), memberId = 2,
            wallClock = { wallStart + testScheduler.currentTime }, onChat = { keptBySam += it })
        runCurrent()

        kim.broadcast("Bar is full")
        runCurrent()
        val id = sam.board.broadcasts.value.single().id
        kim.editBroadcast(id, "Bar is full, use door 2")
        sam.react(id, "👍")
        sam.pin(id, pinned = true)
        kim.reportSighting("17", ZoneId(1))
        kim.setBusy(true)
        runCurrent()
        kim.deleteBroadcast(id)
        // A chat message with an implausible time is never applied, so it is not kept either.
        val cipher = fairylight.sunken.dev.crypto.TinkTeamCipher(team)
        val future = fairylight.core.team.TeamMessage.Broadcast(fairylight.core.MessageId(5), wallStart + 3_600_000 * 5, "From the future", "Mallory", member = 9)
        a.send(fairylight.core.TeamPayload(team.event.version, cipher.seal(fairylight.core.team.TeamCodec.encode(future))), eventId)
        runCurrent()

        assertEquals(listOf("Broadcast", "BroadcastDelete", "BroadcastEdit", "BroadcastPin", "BroadcastReaction"), keptBySam.map { it.javaClass.simpleName }.sorted())
        assertEquals(keptBySam.toSet(), keptByKim.toSet())
    }

    @Test
    fun the_chat_from_before_a_restart_shows_again_without_sending_or_ringing_anything() = runTest {
        val world = World(this)
        val teamNode = world.node(2)
        val hello = fairylight.core.team.TeamMessage.Broadcast(fairylight.core.MessageId(1), 1_000, "Bar is full", "Sam", member = 2)
        val reply = fairylight.core.team.TeamMessage.Broadcast(fairylight.core.MessageId(2), 1_100, "On my way", "Kim", member = 1, replyTo = hello.id)
        val wrong = fairylight.core.team.TeamMessage.Broadcast(fairylight.core.MessageId(3), 1_200, "Wrong chat", "Kim", member = 1)
        val kept = listOf(
            hello,
            reply,
            wrong,
            fairylight.core.team.TeamMessage.BroadcastEdit(hello.id, 1_300, "Bar is full, use door 2", member = 2),
            fairylight.core.team.TeamMessage.BroadcastDelete(wrong.id, 1_350, member = 1),
            fairylight.core.team.TeamMessage.BroadcastReaction(hello.id, 1_400, member = 1, name = "Kim", emoji = "👍"),
            fairylight.core.team.TeamMessage.BroadcastPin(reply.id, 1_450, member = 2, name = "Sam", pinned = true),
        )
        val handedOn = mutableListOf<fairylight.core.team.TeamMessage>()

        val session = TeamSession(team, teamNode, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, chatBefore = kept, onChat = { handedOn += it })
        // Notifications take what a new session shows as known, so the kept chat must be shown at once.
        val notes = TeamNotes(myMember = 1, isOwn = session::isOwn)
        notes.update(TeamState(session.inbox.alerts.value, broadcasts = session.board.broadcasts.value))
        runCurrent()
        val news = notes.update(TeamState(session.inbox.alerts.value, broadcasts = session.board.broadcasts.value))

        val chat = session.board.broadcasts.value
        assertEquals(listOf(wrong.id to "", reply.id to "On my way", hello.id to "Bar is full, use door 2"), chat.map { it.id to it.text })
        assertEquals(listOf(true, false, false), chat.map { it.deleted })
        assertEquals(listOf("👍"), chat.single { it.id == hello.id }.reactions.map { it.emoji })
        assertEquals(listOf(reply.id), session.board.pinned.value.map { it.id })
        assertEquals(false, session.inbox.ringing.value)
        assertEquals(emptyList<NoteChange>(), news)
        assertEquals(emptyList<fairylight.core.team.TeamMessage>(), handedOn)
        val sent = teamNode.held().mapNotNull { session.readTeam(it.body) }
        assertTrue(sent.toString(), sent.all { it is fairylight.core.team.TeamMessage.Status })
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
    fun the_guest_learns_that_the_alert_was_resolved_and_a_teammates_call_sends_no_reply() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val kim = session(world, world.node(2), "Kim")
        val tracker = fairylight.core.GuestAlertTracker(world.clock, TinkReplyVerifier(entrance))
        backgroundScope.followNode(tracker, guestNode)
        runCurrent()
        val alert = guestNode.send(GuestAlert(null), eventId).also { tracker.onSent(it) }
        runCurrent()

        kim.resolve(alert.id)
        runCurrent()

        assertEquals(fairylight.core.GuestPhase.RESOLVED, tracker.state.value.phase)
        fun replies() = guestNode.held().count { (it.body as? fairylight.core.AlertReply)?.kind == fairylight.core.ReplyKind.RESOLVED }
        assertEquals(1, replies())
        kim.callTeam(ZoneId(0))
        kim.resolve(kim.inbox.alerts.value.first { it.teammate != null }.id)
        runCurrent()
        assertEquals("a guest has nothing to do with it", 1, replies())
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
        captured.clear()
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
        runCurrent()
        captured.clear()
        kim.reportSighting("17", ZoneId(1))
        runCurrent()
        val sighting = captured.single()
        // A later phone hears the same message after it travelled for ten minutes.
        val c = world.node(5)
        val late = session(world, c, "Lee")
        world.air.link(PeerId(3), PeerId(5))
        runCurrent()
        val sentAt = wallStart + testScheduler.currentTime
        advanceTimeBy(60_000)
        val aged = sighting.copy(ageMillis = 600_000)
        world.air.radioFor(PeerId(3)).broadcast(aged)
        runCurrent()
        assertEquals("a relay cannot change the time", sentAt, late.sightings.entries.value.single().atWall)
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
    fun im_coming_never_answers_a_call_the_guest_took_back() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val atGuest = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { guestNode.delivered.collect { atGuest += it } }
        val kim = session(world, teamNode, "Kim")
        runCurrent()
        val secret = fairylight.core.CancelProof.newSecret(kotlin.random.Random(4))
        val alert = guestNode.send(GuestAlert(null), eventId, id = fairylight.core.CancelProof.alertIdFor(secret))
        runCurrent()
        guestNode.send(fairylight.core.GuestCancel(alert.id, secret), eventId)
        runCurrent()
        kim.imComing(alert.id)
        runCurrent()
        assertTrue(atGuest.none { (it.body as? fairylight.core.AlertReply)?.kind == fairylight.core.ReplyKind.COMING })
    }

    @Test
    fun team_messages_with_implausible_times_are_ignored() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val sam = session(world, b, "Sam")
        runCurrent()
        val cipher = fairylight.sunken.dev.crypto.TinkTeamCipher(team)
        val future = fairylight.core.team.TeamMessage.Sighting(fairylight.core.MessageId(5), wallStart + 3_600_000 * 5, "17", ZoneId(0), "Mallory")
        a.send(fairylight.core.TeamPayload(team.event.version, cipher.seal(fairylight.core.team.TeamCodec.encode(future))), eventId)
        runCurrent()
        assertTrue(sam.sightings.entries.value.isEmpty())
    }

    @Test
    fun without_a_name_this_phone_goes_by_the_fallback_name_it_was_given() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val nameless = TeamSession(team, a, backgroundScope, world.clock, reporterName = { null }, fallbackName = { "Équipe" }, random = Random(1), memberId = 1, wallClock = { wallStart + testScheduler.currentTime })
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()

        nameless.broadcast("On my way")
        runCurrent()

        assertEquals("Équipe", sam.board.broadcasts.value.single().from)
    }

    @Test
    fun back_from_guest_mode_a_member_is_not_in_their_own_list_and_on_duty_for_the_others() = runTest {
        val world = World(this)
        val a = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val sam = session(world, world.node(2), "Sam", seed = 2)
        val before = session(world, a, "Kim")
        runCurrent()
        before.announceGuestMode()
        runCurrent()
        val away = sam.board.statuses.value.single { it.name == "Kim" }.offDuty
        before.close()
        advanceTimeBy(100)

        val back = session(world, a, "Kim")
        runCurrent()

        assertEquals(true, away)
        assertEquals(listOf("Sam"), back.board.statuses.value.map { it.name })
        assertEquals(false, sam.board.statuses.value.single { it.name == "Kim" }.offDuty)
    }

    @Test
    fun broadcast_status_and_missing_persons_reach_the_other_phone() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim", seed = 1)
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        kim.broadcast("Meet at the bar")
        kim.setBusy(true)
        kim.reportMissing("17", "Red jacket")
        runCurrent()
        assertEquals("Meet at the bar", sam.board.broadcasts.value.single().text)
        assertEquals("the sender is recognisable as kim's phone", kim.memberId, sam.board.broadcasts.value.single().member)
        assertEquals(true, sam.board.statuses.value.single { it.name == "Kim" }.busy)
        val missing = sam.board.missing.value.single()
        assertEquals("17", missing.who)
        sam.markFound(missing.id)
        runCurrent()
        assertEquals("Sam", kim.board.missing.value.single().foundBy)
    }

    @Test
    fun without_missing_persons_a_phone_neither_reports_nor_takes_them_in() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        // Same keys, so only the event's switch keeps Sam from showing what Kim sends.
        val without = fairylight.core.event.TeamCode(team.event.copy(missingPersons = false), team.teamKey, team.signingKey, team.wristPrivateKey)
        val kim = session(world, a, "Kim", seed = 1)
        val sam = session(world, b, "Sam", seed = 2, code = without)
        runCurrent()

        kim.reportMissing("17", "Red jacket")
        kim.broadcast("Meet at the bar")
        runCurrent()
        val reported = kim.board.missing.value.single()

        assertEquals(emptyList<fairylight.core.team.MissingPerson>(), sam.board.missing.value)
        assertEquals("other messages still arrive", "Meet at the bar", sam.board.broadcasts.value.single().text)
        assertEquals(false, sam.reportMissing("18", ""))
        assertEquals(false, sam.markFound(reported.id))
        runCurrent()
        assertEquals("nothing was sent", listOf(reported.id), kim.board.missing.value.map { it.id })
        assertEquals(null, kim.board.missing.value.single().foundBy)
        assertEquals(emptyList<fairylight.core.team.MissingPerson>(), sam.board.missing.value)
    }

    @Test
    fun a_reply_an_edit_and_a_delete_reach_the_other_phone() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim", seed = 1)
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        kim.broadcast("Meet at the bar")
        kim.broadcast("Wrong chat")
        runCurrent()
        val idOf = { text: String -> sam.board.broadcasts.value.single { it.text == text }.id }
        val meet = idOf("Meet at the bar")
        val wrong = idOf("Wrong chat")

        sam.broadcast("On my way", replyTo = meet)
        val edited = kim.editBroadcast(meet, "Meet at the stage")
        val deleted = kim.deleteBroadcast(wrong)
        runCurrent()

        assertTrue(edited && deleted)
        listOf(kim, sam).forEach { phone ->
            val chat = phone.board.broadcasts.value.associateBy { it.id }
            assertEquals("Meet at the stage", chat.getValue(meet).text)
            assertTrue(chat.getValue(meet).edited)
            assertTrue(chat.getValue(wrong).deleted)
            assertEquals(meet, chat.values.single { it.text == "On my way" }.replyTo)
        }
    }

    @Test
    fun a_reaction_and_taking_it_back_reach_the_other_phone() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim", seed = 1)
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        kim.broadcast("Meet at the bar")
        runCurrent()
        val id = sam.board.broadcasts.value.single().id

        val reacted = sam.react(id, "👍")
        runCurrent()
        val seen = kim.board.broadcasts.value.single().reactions.map { it.name to it.emoji }
        advanceTimeBy(1_000)
        val takenBack = sam.react(id, null)
        runCurrent()

        assertTrue(reacted && takenBack)
        assertEquals(listOf("Sam" to "👍"), seen)
        listOf(kim, sam).forEach { assertEquals(emptyList<fairylight.core.team.Reaction>(), it.board.broadcasts.value.single().reactions) }
    }

    @Test
    fun a_pin_and_an_unpin_reach_the_other_phone() = runTest {
        val world = World(this)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, world.node(2), "Kim", seed = 1)
        val sam = session(world, world.node(3), "Sam", seed = 2)
        runCurrent()
        kim.broadcast("Meeting point moved to the garden")
        runCurrent()
        val id = sam.board.broadcasts.value.single().id

        val pinned = sam.pin(id, pinned = true)
        runCurrent()
        val seen = kim.board.pinned.value
        advanceTimeBy(1_000)
        val unpinned = kim.pin(id, pinned = false)
        runCurrent()

        assertTrue(pinned && unpinned)
        assertEquals(listOf(id to "Sam"), seen.map { it.id to it.by })
        listOf(kim, sam).forEach { assertEquals(emptyList<fairylight.core.team.PinnedMessage>(), it.board.pinned.value) }
    }

    @Test
    fun pinning_a_fourth_message_replaces_the_oldest_pin_for_good() = runTest {
        val world = World(this)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, world.node(2), "Kim", seed = 1)
        val sam = session(world, world.node(3), "Sam", seed = 2)
        runCurrent()
        listOf("one", "two", "three", "four").forEach { kim.broadcast(it); advanceTimeBy(1_000) }
        runCurrent()
        val idOf = { text: String -> kim.board.broadcasts.value.single { it.text == text }.id }

        listOf("one", "two", "three", "four").forEach { kim.pin(idOf(it), pinned = true); advanceTimeBy(1_000) }
        runCurrent()
        val pinned = sam.board.pinned.value.map { it.id }
        kim.pin(idOf("four"), pinned = false)
        runCurrent()

        assertEquals(listOf("four", "three", "two").map(idOf), pinned)
        listOf(kim, sam).forEach { assertEquals(listOf("three", "two").map(idOf), it.board.pinned.value.map { p -> p.id }) }
    }

    @Test
    fun only_a_message_on_this_phone_and_not_deleted_is_pinned() = runTest {
        val world = World(this)
        val kim = session(world, world.node(2), "Kim", seed = 1)
        runCurrent()
        kim.broadcast("Wrong chat")
        runCurrent()
        val id = kim.board.broadcasts.value.single().id
        kim.deleteBroadcast(id)

        assertEquals(listOf(false, false), listOf(kim.pin(id, pinned = true), kim.pin(fairylight.core.MessageId(404), pinned = true)))
    }

    @Test
    fun no_reaction_goes_to_a_deleted_or_unknown_message_or_with_more_than_an_emoji() = runTest {
        val world = World(this)
        val kim = session(world, world.node(2), "Kim", seed = 1)
        runCurrent()
        kim.broadcast("Wrong chat")
        runCurrent()
        val id = kim.board.broadcasts.value.single().id

        val tooLong = kim.react(id, "x".repeat(fairylight.core.team.TeamMessage.MAX_REACTION_LENGTH + 1))
        kim.deleteBroadcast(id)
        val toDeleted = kim.react(id, "👍")
        val toUnknown = kim.react(fairylight.core.MessageId(404), "👍")

        assertEquals(listOf(false, false, false), listOf(tooLong, toDeleted, toUnknown))
    }

    @Test
    fun only_the_sender_edits_or_deletes_and_only_within_five_minutes() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim", seed = 1)
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        kim.broadcast("Meet at the bar")
        runCurrent()
        val id = sam.board.broadcasts.value.single().id

        val byOther = sam.editBroadcast(id, "Meet at the stage") || sam.deleteBroadcast(id)
        advanceTimeBy(fairylight.core.team.TeamMessage.EDIT_WINDOW_MILLIS + 1)
        val tooLate = kim.editBroadcast(id, "Meet at the stage") || kim.deleteBroadcast(id)
        runCurrent()

        assertEquals(false, byOther)
        assertEquals(false, tooLate)
        listOf(kim, sam).forEach { assertEquals("Meet at the bar", it.board.broadcasts.value.single().text) }
    }

    @Test
    fun messages_from_an_older_team_code_are_noticed() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val old = session(world, a, "Kim", seed = 1)
        val updated = session(world, b, "Sam", seed = 2)
        updated.adopt(EventKeys.nextTeamVersion(team))
        runCurrent()
        old.broadcast("Still here")
        runCurrent()
        assertTrue(updated.olderCodeSeenAt.value != null)
        assertTrue(updated.board.broadcasts.value.isEmpty())
    }

    @Test
    fun forged_old_version_payloads_do_not_raise_the_banner() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val updated = session(world, b, "Sam", seed = 2)
        updated.adopt(EventKeys.nextTeamVersion(team))
        runCurrent()
        a.send(fairylight.core.TeamPayload(1, ByteArray(60) { 7 }), eventId)
        runCurrent()
        assertEquals(null, updated.olderCodeSeenAt.value)
    }

    @Test
    fun a_teammate_call_rings_the_others_and_shows_who_is_coming() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim", seed = 1)
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        assertTrue(kim.callTeam(ZoneId(1)))
        runCurrent()
        val mine = kim.inbox.alerts.value.single()
        assertTrue(mine.mine)
        assertEquals(false, kim.inbox.ringing.value)
        val heard = sam.inbox.alerts.value.single()
        assertEquals("Kim", heard.teammate)
        assertEquals(ZoneId(1), heard.zone)
        assertEquals(PeerId(2), heard.origin)
        assertTrue(sam.inbox.ringing.value)
        sam.imComing(heard.id)
        runCurrent()
        assertEquals(false, sam.inbox.ringing.value)
        assertTrue(sam.inbox.alerts.value.single().comingIsMe)
        assertEquals("Sam", kim.inbox.alerts.value.single().comingBy)
        assertEquals(TeamAlertPhase.COMING, kim.inbox.alerts.value.single().phase)
    }

    @Test
    fun my_own_call_synced_back_after_a_restart_does_not_ring_me() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val heardAtSam = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { b.delivered.collect { heardAtSam += it } }
        val kim = session(world, a, "Kim", seed = 1)
        session(world, b, "Sam", seed = 2)
        runCurrent()
        heardAtSam.clear()
        kim.callTeam(ZoneId(1))
        runCurrent()
        val callEnvelope = heardAtSam.single()
        kim.close()
        world.air.unlink(PeerId(2), PeerId(3))
        // The same phone after a restart: new node id, same member id for this event; Sam passes the call on again.
        val restarted = world.node(4)
        val again = session(world, restarted, "Kim", seed = 1)
        world.air.link(PeerId(4), PeerId(3))
        runCurrent()
        b.resend(callEnvelope)
        runCurrent()
        val call = again.inbox.alerts.value.single()
        assertTrue(call.mine)
        assertEquals(false, again.inbox.ringing.value)
    }

    private fun TestScope.batteryOfKim(level: BatteryLevel?): fairylight.core.team.NetworkDevice {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        TeamSession(team, a, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, battery = { level })
        val sam = session(world, b, "Sam", seed = 2)
        advanceTimeBy(2 * 60_000)
        runCurrent()
        return sam.network.devices.value.single { it.member == 1L }
    }

    private fun TestScope.heartbeatsIn10Minutes(minutes: Int): Int {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        var count = 0
        backgroundScope.launch { b.delivered.collect { if (it.body is fairylight.core.TeamHeartbeat) count++ } }
        TeamSession(fairylight.core.event.TeamCode(team.event.copy(heartbeatMinutes = minutes), team.teamKey, team.signingKey, team.wristPrivateKey), a, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime })
        advanceTimeBy(10 * 60_000)
        runCurrent()
        return count
    }

    @Test
    fun heartbeats_follow_the_events_interval() = runTest {
        assertTrue(heartbeatsIn10Minutes(1) >= 8)
    }

    @Test
    fun the_usual_interval_sends_few_heartbeats() = runTest {
        assertTrue(heartbeatsIn10Minutes(5) <= 3)
    }

    @Test
    fun heartbeats_carry_the_battery() = runTest {
        val kim = batteryOfKim(BatteryLevel(34, charging = true))
        assertEquals(34, kim.battery)
        assertTrue(kim.charging)
    }

    @Test
    fun with_battery_sharing_off_heartbeats_say_unknown() = runTest {
        assertEquals(null, batteryOfKim(null).battery)
    }

    @Test
    fun a_missing_person_is_described_in_free_text_whatever_guests_may_give() = runTest {
        val world = World(this)
        val numbersOnly = EventKeys.newEvent(eventInfo().copy(identity = fairylight.core.event.GuestIdentity.WRIST_NUMBER))
        val kim = session(world, world.node(2), "Kim", code = numbersOnly)
        assertTrue(kim.reportMissing("Tall, red jacket", ""))
        runCurrent()
        assertEquals("Tall, red jacket", kim.board.missing.value.single().who)
    }

    @Test
    fun public_alerts_cannot_be_sent_when_the_event_does_not_allow_them() = runTest {
        val world = World(this)
        val closed = EventKeys.newEvent(eventInfo().copy(publicAlerts = false))
        val kim = session(world, world.node(2), "Kim", code = closed)
        assertEquals(false, kim.sendPublicAlert("Leave now"))
    }

    @Test
    fun a_sighting_carries_a_short_note() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim", seed = 1)
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        val long = "Tall man, red cap, blue jacket, heading to the side exit near the bar"
        assertTrue(long.length in 41..80)
        assertTrue(kim.reportSighting("17", ZoneId(1), note = "  $long\n"))
        runCurrent()
        assertEquals(long, sam.sightings.entries.value.single().note)
    }

    @Test
    fun a_call_to_an_unknown_zone_is_refused() = runTest {
        val world = World(this)
        val kim = session(world, world.node(2), "Kim")
        assertEquals(false, kim.callTeam(ZoneId(99)))
    }

    @Test
    fun status_carries_name_and_pronouns_and_follows_profile_changes() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        var profile = fairylight.sunken.dev.profile.UserProfile("Kim", "they/them")
        val kim = TeamSession(team, a, backgroundScope, world.clock, reporterName = { profile.display }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, profile = { profile })
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        val first = sam.board.statuses.value.single()
        assertEquals("Kim", first.name)
        assertEquals("they/them", first.pronouns)
        advanceTimeBy(1_000)
        profile = fairylight.sunken.dev.profile.UserProfile("Kim R", null)
        kim.refreshStatus()
        runCurrent()
        val updated = sam.board.statuses.value.single()
        assertEquals("Kim R", updated.name)
        assertEquals(null, updated.pronouns)
    }

    @Test
    fun a_stored_name_that_could_not_be_typed_any_more_still_reaches_the_team() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val profile = fairylight.sunken.dev.profile.UserProfile("DJ 2000 Maximiliane", "they/them")
        val kim = TeamSession(team, a, backgroundScope, world.clock, reporterName = { profile.display }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, profile = { profile })
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        kim.reportMissing("Alex", "")
        runCurrent()

        val status = sam.board.statuses.value.single()
        assertEquals("DJ 2000 Maximiliane", status.name)
        assertEquals("they/them", status.pronouns)
        assertEquals("DJ 2000 Maximiliane", sam.board.missing.value.single().by)
    }

    @Test
    fun a_newly_joined_team_phone_reads_team_messages_it_already_held() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim")
        runCurrent()
        kim.setBusy(true)
        kim.broadcast("Meet at the bar")
        runCurrent()
        // Phone b already stored these (e.g. as a guest) before it scanned the team code.
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        assertEquals(listOf("Kim"), sam.board.statuses.value.map { it.name })
        assertTrue(sam.board.statuses.value.single().busy)
        assertEquals("Meet at the bar", sam.board.broadcasts.value.single().text)
    }

    @Test
    fun the_chosen_status_is_kept_and_restored_before_it_is_announced() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        var saved = false
        val kim = TeamSession(team, a, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, savedBusy = { saved }, onBusy = { saved = it })
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        kim.setBusy(true)
        runCurrent()
        assertTrue("the choice is saved", saved)
        kim.close()
        advanceTimeBy(1_000)
        // After a restart the phone starts from the saved choice and tells the others the same.
        val again = TeamSession(team, a, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(3), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, savedBusy = { saved }, onBusy = { saved = it })
        runCurrent()
        assertTrue(again.busy.value)
        assertTrue(sam.board.statuses.value.single().busy)
    }

    @Test
    fun leaving_tells_the_others() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim")
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        kim.announceLeaving()
        runCurrent()
        assertTrue(sam.board.statuses.value.single().left)
    }

    @Test
    fun pronouns_go_only_with_chat_and_backup_calls() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val profile = fairylight.sunken.dev.profile.UserProfile("Kim", "they/them")
        val kim = TeamSession(team, a, backgroundScope, world.clock, reporterName = { profile.display }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, profile = { profile })
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()
        kim.broadcast("On my way")
        kim.reportSighting("17", ZoneId(0), null)
        kim.reportMissing("Alex", "")
        runCurrent()
        assertEquals("Kim (they/them)", sam.board.broadcasts.value.single().from)
        assertEquals("Kim", sam.sightings.entries.value.single().reporter)
        assertEquals("Kim", sam.board.missing.value.single().by)
    }

    @Test
    fun a_resolved_call_is_reported_on_every_team_phone() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val resolvedAtKim = mutableListOf<fairylight.core.MessageId>()
        val resolvedAtSam = mutableListOf<fairylight.core.MessageId>()
        val kim = TeamSession(team, a, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, onResolved = { resolvedAtKim += it.alertId })
        TeamSession(team, b, backgroundScope, world.clock, reporterName = { "Sam" }, fallbackName = { "Team" }, random = Random(2), memberId = 2,
            wallClock = { wallStart + testScheduler.currentTime }, onResolved = { resolvedAtSam += it.alertId })
        runCurrent()

        kim.resolve(fairylight.core.MessageId(5))
        runCurrent()

        assertEquals(listOf(fairylight.core.MessageId(5)), resolvedAtKim)
        assertEquals(listOf(fairylight.core.MessageId(5)), resolvedAtSam)
    }

    @Test
    fun status_is_kept_for_good_only_when_it_changes() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val heard = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { b.delivered.collect { heard += it } }
        val kim = session(world, a, "Kim")
        runCurrent()

        kim.setBusy(true)
        runCurrent()
        advanceTimeBy(60 * 60_000)
        runCurrent()

        val payloads = heard.count { it.body is fairylight.core.TeamPayload }
        assertEquals("the first status and the change", 2, payloads)
    }

    @Test
    fun a_repeated_status_keeps_the_member_current_and_expires_like_a_heartbeat() = runTest {
        val world = World(this)
        val a = world.node(2)
        val b = world.node(3)
        world.air.link(PeerId(2), PeerId(3))
        val kim = session(world, a, "Kim", seed = 1)
        val sam = session(world, b, "Sam", seed = 2)
        runCurrent()

        advanceTimeBy(31 * 60_000)
        runCurrent()

        assertEquals(wallStart + 30 * 60_000, sam.board.statuses.value.single { it.member == 1L }.lastHeardWall)
        kim.close()
        advanceTimeBy(fairylight.core.MeshStore.HEARTBEAT_LIFETIME_MILLIS)
        val kept = b.held().filter { (sam.readTeam(it.body) as? fairylight.core.team.TeamMessage.Status)?.member == 1L }
        assertTrue("only the first status stays", kept.single().body is fairylight.core.TeamPayload)
    }

    @Test
    fun a_note_that_is_too_long_is_cut_so_the_report_still_arrives() = runTest {
        val world = World(this)
        val a = world.node(1)
        val b = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val kim = session(world, a, "Kim")
        val sam = session(world, b, "Sam")
        runCurrent()

        assertTrue(kim.reportSighting("17", ZoneId(1), "n".repeat(300)))
        assertTrue(kim.reportSighting("18", ZoneId(1), "😀".repeat(100)))
        runCurrent()

        val notes = sam.sightings.entries.value.associate { it.who to it.note }
        assertEquals("n".repeat(200), notes["17"])
        assertEquals("as many as fit into the message", "😀".repeat(63), notes["18"])
    }

    @Test
    fun a_message_to_all_guests_has_at_most_a_hundred_characters() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val log = guestLog()
        backgroundScope.launch { guestNode.delivered.collect(log::onDelivered) }
        val kim = session(world, teamNode, "Kim")
        runCurrent()

        assertTrue(kim.sendPublicAlert("m".repeat(150)))
        runCurrent()

        assertEquals("m".repeat(100), log.alerts.value.single().text)
    }

    @Test
    fun public_alerts_reach_guests_only_when_signed() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val log = guestLog()
        backgroundScope.launch { guestNode.delivered.collect(log::onDelivered) }
        val kim = session(world, teamNode, "Kim")
        runCurrent()
        assertTrue(kim.sendPublicAlert("Please leave by the main stairs"))
        teamNode.send(fairylight.core.PublicAlert(wallStart, "Forged", ByteArray(64)), eventId)
        runCurrent()
        assertEquals(listOf("Please leave by the main stairs"), log.alerts.value.map { it.text })
    }

    private fun guestLog(): fairylight.core.PublicAlertLog {
        val verifier = fairylight.sunken.dev.crypto.TinkPublicAlertVerifier(entrance)
        return fairylight.core.PublicAlertLog(eventId, verifier::verify, verifier::verifyWithdrawal)
    }

    @Test
    fun a_team_member_takes_a_public_alert_back_on_every_phone() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        val teamNode = world.node(2)
        world.air.link(PeerId(1), PeerId(2))
        val atGuest = guestLog()
        val own = guestLog()
        backgroundScope.launch { guestNode.delivered.collect(atGuest::onDelivered) }
        val kim = TeamSession(team, teamNode, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, onOwnMessage = own::onDelivered)
        runCurrent()
        assertTrue(kim.sendPublicAlert("Bar closes"))
        runCurrent()
        val shown = atGuest.alerts.value.single()
        assertEquals("the sender sees its own alert", listOf("Bar closes"), own.alerts.value.map { it.text })
        kim.withdrawPublicAlert(shown.id)
        runCurrent()
        assertTrue(atGuest.alerts.value.isEmpty())
        assertTrue(own.alerts.value.isEmpty())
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

    @Test
    fun an_alert_sent_outside_an_event_reaches_no_team() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val kim = session(world, world.node(2), "Kim")
        runCurrent()

        guestNode.send(GuestAlert(null), eventId = null)
        runCurrent()

        assertTrue(kim.inbox.alerts.value.isEmpty())
    }

    @Test
    fun a_made_up_cancel_does_not_close_an_alert() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val kim = session(world, world.node(2), "Kim")
        runCurrent()
        val secret = fairylight.core.CancelProof.newSecret(Random(7))
        val alert = guestNode.send(GuestAlert(null), eventId = team.event.eventId, id = fairylight.core.CancelProof.alertIdFor(secret))
        runCurrent()

        guestNode.send(fairylight.core.GuestCancel(alert.id, fairylight.core.CancelProof.newSecret(Random(8))), eventId = team.event.eventId)
        runCurrent()

        assertEquals(TeamAlertPhase.NEW, kim.inbox.alerts.value.single().phase)
    }

    private fun TestScope.following(world: World, node: MeshNode, zone: MutableStateFlow<ZoneId?>, heard: () -> ZoneId?) =
        TeamSession(team, node, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, zoneForAlerts = { zone.value },
            strongestBeaconZone = heard, onNearZone = { zone.value = it })

    @Test
    fun a_beacon_coming_near_switches_the_own_zone_and_leaving_it_keeps_that_zone() = runTest {
        val world = World(this)
        val zone = MutableStateFlow<ZoneId?>(ZoneId(0))
        var heard: ZoneId? = null
        val session = following(world, world.node(2), zone) { heard }
        runCurrent()
        assertEquals(ZoneId(0), zone.value)

        heard = ZoneId(1)
        advanceTimeBy(10_001)
        assertEquals(ZoneId(1), zone.value)
        assertEquals(ZoneId(1), session.nearZone.value)

        heard = null
        advanceTimeBy(10_001)
        assertEquals(ZoneId(1), zone.value)
        assertEquals(null, session.nearZone.value)
    }

    @Test
    fun a_zone_picked_beside_a_beacon_stays_until_another_beacon_is_nearest() = runTest {
        val world = World(this)
        val zone = MutableStateFlow<ZoneId?>(null)
        var heard: ZoneId? = ZoneId(1)
        following(world, world.node(2), zone) { heard }
        runCurrent()
        assertEquals(ZoneId(1), zone.value)

        zone.value = null
        advanceTimeBy(60_000)
        assertEquals("stays while the same beacon is heard", null, zone.value)

        heard = ZoneId(0)
        advanceTimeBy(10_001)
        assertEquals(ZoneId(0), zone.value)
    }

    @Test
    fun a_beacon_in_a_zone_the_event_does_not_have_is_ignored() = runTest {
        val world = World(this)
        val zone = MutableStateFlow<ZoneId?>(ZoneId(0))
        val session = following(world, world.node(2), zone) { ZoneId(42) }
        advanceTimeBy(10_001)
        assertEquals(ZoneId(0), zone.value)
        assertEquals(null, session.nearZone.value)
    }

    @Test
    fun an_alert_without_a_zone_gets_the_zone_of_a_beacon_heard_only_since_the_last_check() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        // Saving a zone takes a moment: the alert must not get the old one meanwhile.
        val saved = MutableStateFlow<ZoneId?>(ZoneId(0))
        var heard: ZoneId? = null
        val session = TeamSession(team, world.node(2), backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, zoneForAlerts = { saved.value },
            strongestBeaconZone = { heard }, onNearZone = { delay(60_000); saved.value = it })
        runCurrent()

        heard = ZoneId(1)
        val alert = guestNode.send(GuestAlert(null), eventId)
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(ZoneId(1), session.inbox.alerts.value.single { it.id == alert.id }.zone)
    }

    @Test
    fun a_beacon_heard_again_after_it_was_gone_replaces_a_zone_picked_meanwhile() = runTest {
        val world = World(this)
        val zone = MutableStateFlow<ZoneId?>(null)
        var heard: ZoneId? = ZoneId(1)
        following(world, world.node(2), zone) { heard }
        runCurrent()
        zone.value = ZoneId(0)
        heard = null
        advanceTimeBy(10_001)
        assertEquals(ZoneId(0), zone.value)

        heard = ZoneId(1)
        advanceTimeBy(10_001)
        assertEquals(ZoneId(1), zone.value)
    }

    @Test
    fun a_zone_that_could_not_be_saved_is_tried_again() = runTest {
        val world = World(this)
        val zone = MutableStateFlow<ZoneId?>(ZoneId(0))
        var full = true
        TeamSession(team, world.node(2), backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, zoneForAlerts = { zone.value },
            strongestBeaconZone = { ZoneId(1) }, onNearZone = { if (full) throw java.io.IOException("full"); zone.value = it })
        advanceTimeBy(5_000)
        assertEquals(ZoneId(0), zone.value)

        full = false
        advanceTimeBy(20_001)
        assertEquals(ZoneId(1), zone.value)
    }

    @Test
    fun after_a_failed_save_a_zone_picked_by_hand_counts_for_alerts_and_stays() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val zone = MutableStateFlow<ZoneId?>(null)
        var saves = 0
        val session = TeamSession(team, world.node(2), backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, zoneForAlerts = { zone.value },
            strongestBeaconZone = { ZoneId(1) }, onNearZone = { saves++; throw java.io.IOException("full") })
        runCurrent()
        zone.value = ZoneId(0)
        advanceTimeBy(1_000)
        val alert = guestNode.send(GuestAlert(null), eventId)
        advanceTimeBy(60_000)

        assertEquals(ZoneId(0), session.inbox.alerts.value.single { it.id == alert.id }.zone)
        assertEquals(1, saves)
    }

    @Test
    fun an_alert_right_after_the_save_does_not_get_the_zone_from_before() = runTest {
        val world = World(this)
        val guestNode = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        // The stored zone shows a while after the save has returned.
        val shown = MutableStateFlow<ZoneId?>(ZoneId(0))
        val session = TeamSession(team, world.node(2), backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, zoneForAlerts = { shown.value },
            strongestBeaconZone = { ZoneId(1) }, onNearZone = { zone -> backgroundScope.launch { delay(5_000); shown.value = zone } })
        runCurrent()
        val alert = guestNode.send(GuestAlert(null), eventId)
        advanceTimeBy(2_000)

        assertEquals(ZoneId(1), session.inbox.alerts.value.single { it.id == alert.id }.zone)
    }

    /** A phone that holds [messages] from before a restart. */
    private fun restarted(world: World, id: Int, vararg messages: fairylight.core.HeldMessage) = world.node(id).also { it.restore(messages.toList()) }

    private fun TestScope.restartedSession(world: World, node: MeshNode, scope: kotlinx.coroutines.CoroutineScope = backgroundScope, zone: ZoneId? = null, meshRunning: suspend () -> Unit = {}) =
        TeamSession(team, node, scope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, zoneForAlerts = { zone },
            fromBeforeRestart = node.held().map { it.id }.toSet(), awaitMesh = meshRunning)

    private fun oldAlert(zone: ZoneId? = ZoneId(1)) =
        fairylight.core.HeldMessage(fairylight.core.Envelope(fairylight.core.MessageId(500), eventId, PeerId(1), hops = 1, ageMillis = 30_000, body = GuestAlert(zone)), own = false)

    @Test
    fun an_alert_from_before_a_restart_never_rings_when_a_teammate_tells_in_time_that_they_are_coming() = runTest {
        val world = World(this)
        val samsNode = restarted(world, 3, oldAlert())
        val sam = session(world, samsNode, "Sam", seed = 2)
        runCurrent()
        sam.imComing(oldAlert().envelope.id)
        runCurrent()
        val node = restarted(world, 2, oldAlert())
        val kim = restartedSession(world, node)
        val plans = ringPlansOf(kim)
        runCurrent()

        advanceTimeBy(TeamSession.CATCH_UP_MILLIS / 2)
        node.applySync(samsNode.answerSync(node.syncRequest()), from = PeerId(3))
        advanceTimeBy(TeamSession.CATCH_UP_MILLIS)
        runCurrent()

        assertEquals(TeamAlertPhase.COMING, kim.inbox.alerts.value.single().phase)
        assertEquals(listOf<RingPlan?>(null), plans)
    }

    @Test
    fun a_new_alert_rings_at_once_right_after_a_restart() = runTest {
        val world = World(this)
        val guest = world.node(1)
        world.air.link(PeerId(1), PeerId(2))
        val kim = restartedSession(world, restarted(world, 2, oldAlert()))
        val plans = ringPlansOf(kim)
        runCurrent()

        val alert = guest.send(GuestAlert(ZoneId(0)), eventId)
        runCurrent()

        assertEquals(alert.id, plans.last()?.alert?.id)
    }

    @Test
    fun the_wait_for_news_starts_only_once_the_mesh_runs() = runTest {
        val world = World(this)
        val running = MutableStateFlow(false)
        val kim = restartedSession(world, restarted(world, 2, oldAlert()), meshRunning = { running.first { it } })
        val plans = ringPlansOf(kim)
        advanceTimeBy(10 * TeamSession.CATCH_UP_MILLIS)
        running.value = true
        advanceTimeBy(TeamSession.CATCH_UP_MILLIS - 1)
        runCurrent()
        val justBefore = plans.last()
        advanceTimeBy(1)
        runCurrent()

        assertEquals(null, justBefore)
        assertEquals(oldAlert().envelope.id, plans.last()?.alert?.id)
    }

    @Test
    fun an_alert_from_before_a_restart_gets_no_zone_from_where_this_phone_is_now() = runTest {
        val world = World(this)
        val kim = restartedSession(world, restarted(world, 2, oldAlert(zone = null)), zone = ZoneId(1))
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(null, kim.inbox.alerts.value.single().zone)
    }

    @Test
    fun held_messages_can_be_read_while_the_session_is_still_being_built() = runTest {
        val world = World(this)
        val before = world.node(2)
        session(world, before, "Kim").reportSighting("4711", ZoneId(0))
        val node = restarted(world, 3, *before.heldMessages().toTypedArray(), oldAlert())
        // Runs every launch at once, inside the constructor, as another thread may.
        val atOnce = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined + kotlinx.coroutines.Job(backgroundScope.coroutineContext[kotlinx.coroutines.Job]))

        val kim = restartedSession(world, node, scope = atOnce)

        assertTrue(kim.isOwn(kim.sightings.entries.value.single().id))
        assertEquals(1, kim.inbox.alerts.value.size)
    }

    @Test
    fun only_messages_taken_in_before_a_new_team_code_count_after_a_restart() = runTest {
        val world = World(this)
        val lost = world.node(3)
        val node = world.node(2)
        world.air.link(PeerId(2), PeerId(3))
        var kept = emptyList<OlderTeamCode>()
        val before = TeamSession(team, node, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, onOlderCodes = { kept = it })
        val lostPhone = session(world, lost, "Lost", seed = 3)
        runCurrent()
        lostPhone.reportSighting("1", ZoneId(0), "before")
        runCurrent()
        val newer = EventKeys.nextTeamVersion(team)
        before.adopt(newer)
        lostPhone.reportSighting("2", ZoneId(0), "after")
        runCurrent()

        val after = TeamSession(newer, restarted(world, 4, *node.heldMessages().toTypedArray()), backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" },
            random = Random(1), memberId = 1, wallClock = { wallStart + testScheduler.currentTime }, olderCodes = kept)
        runCurrent()

        assertEquals(listOf("before"), after.sightings.entries.value.map { it.note })
    }

    /** The session of a phone that knows [code] and tells of the older codes it keeps. */
    private fun TestScope.keepingSession(world: World, node: MeshNode, code: fairylight.core.event.TeamCode, olderCodes: List<OlderTeamCode> = emptyList(), onOlderCodes: (List<OlderTeamCode>) -> Unit = {}) =
        TeamSession(code, node, backgroundScope, world.clock, reporterName = { "Kim" }, fallbackName = { "Team" }, random = Random(1), memberId = 1,
            wallClock = { wallStart + testScheduler.currentTime }, olderCodes = olderCodes, onOlderCodes = onOlderCodes)

    @Test
    fun a_lost_phone_cannot_reuse_the_id_of_an_earlier_message_after_a_restart() = runTest {
        val world = World(this)
        val lost = world.node(3)
        val node = world.node(2)
        world.air.link(PeerId(2), PeerId(3))
        var kept = emptyList<OlderTeamCode>()
        val before = keepingSession(world, node, team) { kept = it }
        val lostPhone = session(world, lost, "Lost", seed = 3)
        runCurrent()
        lostPhone.reportSighting("1", ZoneId(0), "before")
        runCurrent()
        val genuine = node.held().single { (before.readTeam(it.body) as? fairylight.core.team.TeamMessage.Sighting)?.note == "before" }
        val newer = EventKeys.nextTeamVersion(team)
        before.adopt(newer)
        lostPhone.reportSighting("2", ZoneId(0), "forged")
        runCurrent()
        val forged = lost.held().single { (lostPhone.readTeam(it.body) as? fairylight.core.team.TeamMessage.Sighting)?.note == "forged" }.copy(id = genuine.id)

        val after = keepingSession(world, restarted(world, 4, fairylight.core.HeldMessage(forged, own = false)), newer, kept)
        runCurrent()

        assertEquals(emptyList<String>(), after.sightings.entries.value.map { it.note })
    }

    @Test
    fun messages_of_two_team_codes_with_the_same_version_survive_a_restart() = runTest {
        val world = World(this)
        val node = world.node(2)
        var kept = emptyList<OlderTeamCode>()
        val mine = EventKeys.nextTeamVersion(team)
        val winning = EventKeys.nextTeamVersion(team)
        val newest = EventKeys.nextTeamVersion(winning)
        val before = keepingSession(world, node, mine) { kept = it }
        runCurrent()
        before.reportSighting("1", ZoneId(0), "mine")
        before.adopt(winning)
        before.reportSighting("2", ZoneId(0), "winning")
        runCurrent()
        val afterFirst = keepingSession(world, restarted(world, 4, *node.heldMessages().toTypedArray()), winning, kept)
        before.adopt(newest)
        val afterSecond = keepingSession(world, restarted(world, 5, *node.heldMessages().toTypedArray()), newest, kept)
        runCurrent()

        for (after in listOf(afterFirst, afterSecond)) assertEquals(setOf("mine", "winning"), after.sightings.entries.value.map { it.note }.toSet())
    }
}
