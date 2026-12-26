package fairylight.sunken.dev.ui.history

import androidx.lifecycle.viewModelScope
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.TeamPayload
import fairylight.core.ZoneId
import fairylight.core.team.TeamMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = 1_000_000L
    private val chat = TeamMessage.Broadcast(MessageId(9), now, "Meet at the bar", "Kim", member = 3)

    private val held = mutableListOf(env(1, GuestAlert(ZoneId(0))))
    private val delivered = MutableSharedFlow<Envelope>(extraBufferCapacity = 64)
    private val keys = MutableStateFlow<Any?>("guest")
    private var holdReads = 0
    private var teamReads = 0
    private var canReadTeam = false

    private fun env(id: Long, body: fairylight.core.Body) = Envelope(MessageId(id), EventId(1), PeerId(5), 1, ageMillis = 1_000, body = body)

    private fun TestScope.viewModel() = HistoryViewModel(
        held = { holdReads++; held.toList() },
        delivered = delivered,
        keys = keys,
        ownEvent = { EventId(1) },
        readTeam = { teamReads++; chat.takeIf { canReadTeam } },
        readWrist = { null },
        wallClock = { now },
        work = StandardTestDispatcher(testScheduler),
        allowed = { true },
    )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_list_holds_what_the_phone_holds_and_follows_new_messages() = runTest(dispatcher) {
        val vm = viewModel()
        backgroundScope.launch { vm.items.collect {} }
        runCurrent()
        val first = vm.items.value.map { it.id }

        held += env(2, GuestAlert(null))
        delivered.emit(held.last())
        advanceTimeBy(1_000)

        assertEquals(listOf(1L), first)
        assertEquals(setOf(1L, 2L), vm.items.value.map { it.id }.toSet())
        vm.viewModelScope.cancel()
    }

    @Test
    fun each_message_is_opened_once_until_the_keys_change() = runTest(dispatcher) {
        held += env(3, TeamPayload(1, byteArrayOf(1)))
        val vm = viewModel()
        backgroundScope.launch { vm.items.collect {} }
        runCurrent()
        repeat(3) { i ->
            held += env(10L + i, GuestAlert(null))
            delivered.emit(held.last())
            advanceTimeBy(1_000)
        }
        val readsBeforeKeysChanged = teamReads

        canReadTeam = true
        keys.value = "team"
        advanceTimeBy(1_000)

        assertEquals(1, readsBeforeKeysChanged)
        assertEquals(chat, vm.items.value.single { it.id == 3L }.team)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_burst_of_messages_rebuilds_the_list_only_a_few_times() = runTest(dispatcher) {
        val vm = viewModel()
        backgroundScope.launch { vm.items.collect {} }
        runCurrent()
        val readsAtStart = holdReads

        repeat(50) { delivered.emit(env(100L + it, GuestAlert(null))) }
        advanceTimeBy(2_000)

        assertTrue("rebuilt ${holdReads - readsAtStart} times", holdReads - readsAtStart <= 2)
        vm.viewModelScope.cancel()
    }

    @Test
    fun nothing_is_read_while_the_screen_is_not_watched() = runTest(dispatcher) {
        val vm = viewModel()
        runCurrent()

        repeat(5) { delivered.emit(env(100L + it, GuestAlert(null))) }
        advanceTimeBy(10_000)

        assertEquals(0, holdReads)
        vm.viewModelScope.cancel()
    }

    @Test
    fun team_messages_the_event_does_not_take_in_are_no_rows() = runTest(dispatcher) {
        val missing = TeamMessage.Missing(MessageId(8), now, "17", "", "Kim")
        held += env(3, TeamPayload(1, byteArrayOf(1)))
        held += env(4, TeamPayload(1, byteArrayOf(2)))
        val vm = HistoryViewModel(
            held = { held.toList() },
            delivered = delivered,
            keys = keys,
            ownEvent = { EventId(1) },
            readTeam = { body -> if ((body as TeamPayload).ciphertext.single() == 1.toByte()) chat else missing },
            readWrist = { null },
            wallClock = { now },
            work = StandardTestDispatcher(testScheduler),
            allowed = { it !is TeamMessage.Missing },
        )
        backgroundScope.launch { vm.items.collect {} }
        runCurrent()

        assertEquals(setOf(1L, 3L), vm.items.value.map { it.id }.toSet())
        vm.viewModelScope.cancel()
    }

    @Test
    fun chat_edits_and_deletes_show_through_the_message_they_change() = runTest(dispatcher) {
        val delete = TeamMessage.BroadcastDelete(chat.id, now, member = 3)
        held += env(3, TeamPayload(1, byteArrayOf(1)))
        held += env(4, TeamPayload(1, byteArrayOf(2)))
        val vm = HistoryViewModel(
            held = { held.toList() },
            delivered = delivered,
            keys = keys,
            ownEvent = { EventId(1) },
            readTeam = { body -> if ((body as TeamPayload).ciphertext.single() == 1.toByte()) chat else delete },
            readWrist = { null },
            wallClock = { now },
            work = StandardTestDispatcher(testScheduler),
            allowed = { true },
        )
        backgroundScope.launch { vm.items.collect {} }
        runCurrent()

        val team = vm.items.value.filter { it.team != null }

        assertEquals(listOf<TeamMessage>(chat), team.map { it.team })
        assertEquals(true, team.single().chat?.deleted)
        vm.viewModelScope.cancel()
    }
}
