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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TeamViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val hour = 3_600_000L

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.session(eventId: Int, member: Long): TeamSession {
        val clock = MonotonicClock { testScheduler.currentTime }
        val node = MeshNode(PeerId(eventId), InMemoryAir().radioFor(PeerId(eventId)), MeshStore(clock), backgroundScope)
        val team = EventKeys.newEvent(EventInfo(EventId(eventId), "Party", 0, 10 * hour, 1, listOf("Bar")))
        return TeamSession(team, node, backgroundScope, clock, reporterName = { "Kim" }, fallbackName = { "Team" }, memberId = member)
    }

    private fun TestScope.sessionWithNode(eventId: Int): Pair<TeamSession, MeshNode> {
        val clock = MonotonicClock { testScheduler.currentTime }
        val node = MeshNode(PeerId(eventId), InMemoryAir().radioFor(PeerId(eventId)), MeshStore(clock), backgroundScope)
        val team = EventKeys.newEvent(EventInfo(EventId(eventId), "Party", 0, 10 * hour, 1, listOf("Bar")))
        return TeamSession(team, node, backgroundScope, clock, reporterName = { "Kim" }, fallbackName = { "Team" }, memberId = 11L) to node
    }

    private fun sent(session: TeamSession, node: MeshNode) = node.held().mapNotNull { session.readTeam(it.body) }

    private fun TestScope.holdingViewModel(session: TeamSession, sends: kotlinx.coroutines.CoroutineScope, undoMillis: Long = TeamViewModel.UNDO_MILLIS) = TeamViewModel(
        sessions = MutableStateFlow(session),
        myZone = MutableStateFlow(null),
        onZoneUsed = {},
        clock = MonotonicClock { testScheduler.currentTime },
        wallClock = { 0L },
        sends = sends,
        undoMillis = undoMillis,
    )

    @Test
    fun the_zone_of_the_beacon_nearby_follows_what_the_phone_hears() = runTest(dispatcher) {
        val (session, _) = sessionWithNode(eventId = 9)
        var heard: ZoneId? = null
        val vm = TeamViewModel(
            sessions = MutableStateFlow(session),
            myZone = MutableStateFlow(null),
            onZoneUsed = {},
            clock = MonotonicClock { testScheduler.currentTime },
            wallClock = { 0L },
            nearZone = { heard },
        )
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        val before = vm.ui.value.nearZone

        heard = ZoneId(0)
        advanceTimeBy(10_001)

        assertEquals(null, before)
        assertEquals(ZoneId(0), vm.ui.value.nearZone)
        vm.viewModelScope.cancel()
    }

    private fun TestScope.switchingViewModel(session: TeamSession, zone: MutableStateFlow<ZoneId?>, heard: () -> ZoneId?) = TeamViewModel(
        sessions = MutableStateFlow(session),
        myZone = zone,
        onZoneUsed = { zone.value = it },
        clock = MonotonicClock { testScheduler.currentTime },
        wallClock = { 0L },
        nearZone = heard,
    )

    private fun TestScope.sessionWithZones(): TeamSession {
        val clock = MonotonicClock { testScheduler.currentTime }
        val node = MeshNode(PeerId(1), InMemoryAir().radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        val team = EventKeys.newEvent(EventInfo(EventId(10), "Party", 0, 10 * hour, 1, listOf("Bar", "Garden", "Stage")))
        return TeamSession(team, node, backgroundScope, clock, reporterName = { "Kim" }, fallbackName = { "Team" }, memberId = 11L)
    }

    @Test
    fun a_beacon_coming_near_switches_the_own_zone_and_leaving_it_keeps_that_zone() = runTest(dispatcher) {
        val zone = MutableStateFlow<ZoneId?>(ZoneId(0))
        var heard: ZoneId? = null
        val vm = switchingViewModel(sessionWithZones(), zone) { heard }
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        assertEquals(ZoneId(0), zone.value)

        heard = ZoneId(1)
        advanceTimeBy(10_001)
        assertEquals(ZoneId(1), zone.value)

        heard = null
        advanceTimeBy(10_001)
        assertEquals(ZoneId(1), zone.value)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_zone_picked_beside_a_beacon_stays_until_another_beacon_is_nearest() = runTest(dispatcher) {
        val zone = MutableStateFlow<ZoneId?>(null)
        var heard: ZoneId? = ZoneId(1)
        val vm = switchingViewModel(sessionWithZones(), zone) { heard }
        val watching = launch { vm.ui.collect {} }
        runCurrent()

        zone.value = ZoneId(0)
        advanceTimeBy(30_001)
        assertEquals("stays while the same beacon is heard", ZoneId(0), zone.value)

        watching.cancel()
        advanceTimeBy(60_000)
        backgroundScope.launch { vm.ui.collect {} }
        advanceTimeBy(10_001)
        assertEquals("stays when the screen comes back", ZoneId(0), zone.value)

        heard = ZoneId(2)
        advanceTimeBy(10_001)
        assertEquals(ZoneId(2), zone.value)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_beacon_in_a_zone_the_event_does_not_have_is_ignored() = runTest(dispatcher) {
        val zone = MutableStateFlow<ZoneId?>(ZoneId(0))
        val vm = switchingViewModel(sessionWithZones(), zone) { ZoneId(7) }
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()

        assertEquals(ZoneId(0), zone.value)
        assertEquals(null, vm.ui.value.nearZone)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_longer_time_to_take_action_keeps_the_undo_offer_longer() = runTest(dispatcher) {
        val (session, node) = sessionWithNode(eventId = 6)
        val vm = holdingViewModel(session, backgroundScope, undoMillis = 20_000)

        vm.resolve(fairylight.core.MessageId(8))
        advanceTimeBy(TeamViewModel.UNDO_MILLIS + 1)
        val heldAfterFiveSeconds = vm.held.value
        val sentAfterFiveSeconds = sent(session, node).filterIsInstance<fairylight.core.team.TeamMessage.AlertResolved>()
        advanceTimeBy(15_000)

        assertEquals(Held(HeldKind.RESOLVED, fairylight.core.MessageId(8)), heldAfterFiveSeconds)
        assertEquals(emptyList<Any>(), sentAfterFiveSeconds)
        assertEquals(listOf(fairylight.core.MessageId(8)), sent(session, node).filterIsInstance<fairylight.core.team.TeamMessage.AlertResolved>().map { it.alertId })
        vm.viewModelScope.cancel()
    }

    @Test
    fun resolved_goes_to_the_team_only_after_the_undo_window_even_when_the_screen_closes() = runTest(dispatcher) {
        val (session, node) = sessionWithNode(eventId = 3)
        val sends = kotlinx.coroutines.CoroutineScope(dispatcher + kotlinx.coroutines.Job())
        val vm = holdingViewModel(session, sends)

        vm.resolve(fairylight.core.MessageId(42))
        runCurrent()
        val heldBack = sent(session, node).filterIsInstance<fairylight.core.team.TeamMessage.AlertResolved>()
        val shown = vm.held.value
        vm.viewModelScope.cancel()
        advanceTimeBy(TeamViewModel.UNDO_MILLIS + 1)

        assertEquals(emptyList<Any>(), heldBack)
        assertEquals(Held(HeldKind.RESOLVED, fairylight.core.MessageId(42)), shown)
        assertEquals(listOf(fairylight.core.MessageId(42)), sent(session, node).filterIsInstance<fairylight.core.team.TeamMessage.AlertResolved>().map { it.alertId })
        assertEquals(null, vm.held.value)
        sends.cancel()
    }

    @Test
    fun resolved_silences_this_phone_at_once_and_undo_lets_it_ring_again() = runTest(dispatcher) {
        val (session, _) = sessionWithNode(eventId = 7)
        val vm = holdingViewModel(session, backgroundScope)
        val call = fairylight.core.MessageId(9)

        vm.resolve(call)
        val silencedOnTap = session.silenced.value
        vm.undo()
        val afterUndo = session.silenced.value
        vm.resolve(call)
        advanceTimeBy(TeamViewModel.UNDO_MILLIS + 1)

        assertEquals(setOf(call), silencedOnTap)
        assertEquals(emptySet<fairylight.core.MessageId>(), afterUndo)
        assertEquals("stays quiet once the resolution went out", setOf(call), session.silenced.value)
        vm.viewModelScope.cancel()
    }

    @Test
    fun mute_quiets_this_phone_for_the_alert_and_the_screen_shows_it() = runTest(dispatcher) {
        val clock = MonotonicClock { testScheduler.currentTime }
        val air = InMemoryAir()
        val node = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        val guest = MeshNode(PeerId(2), air.radioFor(PeerId(2)), MeshStore(clock), backgroundScope)
        air.link(PeerId(1), PeerId(2))
        val team = EventKeys.newEvent(EventInfo(EventId(8), "Party", 0, 10 * hour, 1, listOf("Bar")))
        val session = TeamSession(team, node, backgroundScope, clock, reporterName = { "Kim" }, fallbackName = { "Team" }, memberId = 11L)
        val vm = holdingViewModel(session, backgroundScope)
        val shown = mutableListOf<TeamUi>()
        backgroundScope.launch { vm.ui.collect { shown += it } }
        runCurrent()
        val call = guest.send(fairylight.core.GuestAlert(ZoneId(0)), EventId(8)).id
        runCurrent()

        vm.mute(call)
        runCurrent()

        assertEquals(mapOf(call to testScheduler.currentTime + fairylight.sunken.dev.team.MUTE_MILLIS), session.muted.value)
        assertEquals(session.muted.value, shown.last().muted)
        vm.viewModelScope.cancel()
    }

    @Test
    fun the_screen_knows_which_alert_this_phone_rings_for() = runTest(dispatcher) {
        val clock = MonotonicClock { testScheduler.currentTime }
        val air = InMemoryAir()
        val node = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        val guest = MeshNode(PeerId(2), air.radioFor(PeerId(2)), MeshStore(clock), backgroundScope)
        air.link(PeerId(1), PeerId(2))
        val team = EventKeys.newEvent(EventInfo(EventId(8), "Party", 0, 10 * hour, 1, listOf("Bar")))
        val session = TeamSession(team, node, backgroundScope, clock, reporterName = { "Kim" }, fallbackName = { "Team" }, memberId = 11L)
        val vm = holdingViewModel(session, backgroundScope)
        val shown = mutableListOf<TeamUi>()
        backgroundScope.launch { vm.ui.collect { shown += it } }
        runCurrent()
        session.setBusy(true)
        runCurrent()
        val call = guest.send(fairylight.core.GuestAlert(ZoneId(0)), EventId(8)).id
        runCurrent()
        val whileBusy = shown.last().ringingHere

        session.setBusy(false)
        runCurrent()
        val whileFree = shown.last().ringingHere
        vm.mute(call)
        runCurrent()

        assertEquals("a busy member's phone stays quiet for a new alert", null, whileBusy)
        assertEquals(call, whileFree)
        assertEquals("a muted alert does not ring here", null, shown.last().ringingHere)
        vm.viewModelScope.cancel()
    }

    @Test
    fun undo_keeps_found_from_ever_going_out() = runTest(dispatcher) {
        val (session, node) = sessionWithNode(eventId = 4)
        val vm = holdingViewModel(session, backgroundScope)

        vm.markFound(fairylight.core.MessageId(7))
        runCurrent()
        vm.undo()
        advanceTimeBy(TeamViewModel.UNDO_MILLIS + 1)

        assertEquals(emptyList<Any>(), sent(session, node).filterIsInstance<fairylight.core.team.TeamMessage.Found>())
        assertEquals(null, vm.held.value)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_second_held_action_sends_the_first_at_once() = runTest(dispatcher) {
        val (session, node) = sessionWithNode(eventId = 5)
        val vm = holdingViewModel(session, backgroundScope)

        vm.resolve(fairylight.core.MessageId(1))
        runCurrent()
        vm.markFound(fairylight.core.MessageId(2))
        runCurrent()

        assertEquals(listOf(fairylight.core.MessageId(1)), sent(session, node).filterIsInstance<fairylight.core.team.TeamMessage.AlertResolved>().map { it.alertId })
        assertEquals(Held(HeldKind.FOUND, fairylight.core.MessageId(2)), vm.held.value)
        vm.viewModelScope.cancel()
    }

    private fun TestScope.viewModel(sessions: MutableStateFlow<TeamSession?>) = TeamViewModel(
        sessions = sessions,
        myZone = MutableStateFlow(null),
        onZoneUsed = {},
        clock = MonotonicClock { testScheduler.currentTime },
        wallClock = { 0L },
    )

    @Test
    fun the_team_home_shows_the_session_of_tonights_event() = runTest(dispatcher) {
        val sessions = MutableStateFlow<TeamSession?>(session(eventId = 1, member = 11))
        val vm = viewModel(sessions)
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        val before = vm.ui.value.myMember

        sessions.value = session(eventId = 2, member = 22)
        runCurrent()

        assertEquals(11L, before)
        assertEquals(22L, vm.ui.value.myMember)
        vm.viewModelScope.cancel()
    }

    @Test
    fun actions_go_to_the_current_session() = runTest(dispatcher) {
        val earlier = session(eventId = 1, member = 11)
        val current = session(eventId = 2, member = 22)
        val sessions = MutableStateFlow<TeamSession?>(earlier)
        val vm = viewModel(sessions)
        sessions.value = current

        vm.broadcast("Meet at the bar")
        runCurrent()

        assertEquals(emptyList<String>(), earlier.board.broadcasts.value.map { it.text })
        assertEquals(listOf("Meet at the bar"), current.board.broadcasts.value.map { it.text })
        vm.viewModelScope.cancel()
    }

    private fun TestScope.zoneViewModel(session: TeamSession, used: MutableList<ZoneId>) = TeamViewModel(
        sessions = MutableStateFlow(session),
        myZone = MutableStateFlow(null),
        onZoneUsed = { used += it },
        clock = MonotonicClock { testScheduler.currentTime },
        wallClock = { hour },
    )

    @Test
    fun calling_the_team_from_a_zone_makes_it_my_zone() = runTest(dispatcher) {
        val used = mutableListOf<ZoneId>()
        val vm = zoneViewModel(session(eventId = 1, member = 11), used)

        vm.callTeam(ZoneId(0))
        runCurrent()

        assertEquals(listOf(ZoneId(0)), used)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_team_call_that_was_not_sent_leaves_my_zone() = runTest(dispatcher) {
        val used = mutableListOf<ZoneId>()
        val vm = zoneViewModel(session(eventId = 1, member = 11), used)

        vm.callTeam(ZoneId(5))
        runCurrent()

        assertEquals(emptyList<ZoneId>(), used)
        vm.viewModelScope.cancel()
    }

    @Test
    fun reporting_from_a_zone_makes_it_my_zone() = runTest(dispatcher) {
        val used = mutableListOf<ZoneId>()
        val vm = zoneViewModel(session(eventId = 1, member = 11), used)

        vm.report("17", ZoneId(0))
        runCurrent()

        assertEquals(listOf(ZoneId(0)), used)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_report_that_was_not_sent_leaves_my_zone() = runTest(dispatcher) {
        val used = mutableListOf<ZoneId>()
        val vm = zoneViewModel(session(eventId = 1, member = 11), used)

        vm.report("17", ZoneId(5))
        runCurrent()

        assertEquals(emptyList<ZoneId>(), used)
        vm.viewModelScope.cancel()
    }

    @Test
    fun no_old_team_code_banner_without_an_old_code_seen() {
        assertFalse(showsOldCodeBanner(olderCodeSeenAt = null, wallNow = hour))
    }

    @Test
    fun the_old_team_code_banner_shows_until_just_before_ten_minutes() {
        assertTrue(showsOldCodeBanner(olderCodeSeenAt = hour, wallNow = hour + 10 * 60_000L - 1))
    }

    @Test
    fun the_old_team_code_banner_goes_after_ten_minutes() {
        assertFalse(showsOldCodeBanner(olderCodeSeenAt = hour, wallNow = hour + 10 * 60_000L))
    }

    @Test
    fun replies_edits_and_deletes_go_out_through_the_session() = runTest {
        val (session, node) = sessionWithNode(31)
        val vm = holdingViewModel(session, backgroundScope)
        vm.broadcast("Meet at the bar")
        runCurrent()
        val id = session.board.broadcasts.value.single().id

        vm.reply("On my way", id)
        vm.editBroadcast(id, "Meet at the stage")
        vm.deleteBroadcast(id)
        runCurrent()

        val out = sent(session, node)
        assertEquals(id, out.filterIsInstance<fairylight.core.team.TeamMessage.Broadcast>().single { it.text == "On my way" }.replyTo)
        assertEquals("Meet at the stage", out.filterIsInstance<fairylight.core.team.TeamMessage.BroadcastEdit>().single().text)
        assertEquals(id, out.filterIsInstance<fairylight.core.team.TeamMessage.BroadcastDelete>().single().broadcastId)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_reaction_goes_out_through_the_session_and_counts_as_used_unless_taken_back() = runTest {
        val (session, node) = sessionWithNode(33)
        val used = mutableListOf<String>()
        val vm = TeamViewModel(
            sessions = MutableStateFlow(session),
            myZone = MutableStateFlow(null),
            onZoneUsed = {},
            clock = MonotonicClock { testScheduler.currentTime },
            wallClock = { 0L },
            sends = backgroundScope,
            onReactionUsed = { used += it },
        )
        vm.broadcast("Meet at the bar")
        runCurrent()
        val id = session.board.broadcasts.value.single().id

        vm.react(id, "🦄")
        runCurrent()
        advanceTimeBy(1_000)
        vm.react(id, null)
        runCurrent()

        val out = sent(session, node).filterIsInstance<fairylight.core.team.TeamMessage.BroadcastReaction>()
        assertEquals(listOf("🦄", null), out.sortedBy { it.atWall }.map { it.emoji })
        assertEquals(listOf("🦄"), used)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_pin_goes_out_through_the_session() = runTest {
        val (session, node) = sessionWithNode(34)
        val vm = holdingViewModel(session, backgroundScope)
        vm.broadcast("Meeting point moved")
        runCurrent()
        val id = session.board.broadcasts.value.single().id

        vm.pin(id, pinned = true)
        runCurrent()

        assertEquals(listOf(id to true), sent(session, node).filterIsInstance<fairylight.core.team.TeamMessage.BroadcastPin>().map { it.broadcastId to it.pinned })
        vm.viewModelScope.cancel()
    }

    @Test
    fun the_session_s_answer_to_an_edit_or_delete_comes_back() = runTest {
        val (session, _) = sessionWithNode(32)
        val vm = holdingViewModel(session, backgroundScope)
        vm.broadcast("Meet at the bar")
        runCurrent()
        val id = session.board.broadcasts.value.single().id
        val unknown = fairylight.core.MessageId(id.value + 1)

        val answers = listOf(vm.editBroadcast(id, "Meet at the stage"), vm.editBroadcast(unknown, "Meet at the stage"), vm.deleteBroadcast(unknown), vm.deleteBroadcast(id))

        assertEquals(listOf(true, false, false, true), answers)
        vm.viewModelScope.cancel()
    }
}
