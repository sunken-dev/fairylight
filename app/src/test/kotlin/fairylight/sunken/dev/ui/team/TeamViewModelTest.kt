package fairylight.sunken.dev.ui.team

import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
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

    private fun TestScope.holdingViewModel(session: TeamSession, sends: kotlinx.coroutines.CoroutineScope) = TeamViewModel(
        sessions = MutableStateFlow(session),
        myZone = MutableStateFlow(null),
        onZoneUsed = {},
        clock = MonotonicClock { testScheduler.currentTime },
        wallClock = { 0L },
        sends = sends,
    )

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

        vm.setBusy(true)
        runCurrent()

        assertEquals(false, earlier.busy.value)
        assertEquals(true, current.busy.value)
        vm.viewModelScope.cancel()
    }
}
