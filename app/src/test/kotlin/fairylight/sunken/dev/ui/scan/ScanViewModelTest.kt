package fairylight.sunken.dev.ui.scan

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.core.EventId
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.event.RefusalReason
import fairylight.sunken.dev.event.ScanOutcome
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.serialization.descriptors.elementNames
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScanViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = System.currentTimeMillis()
    private val aead: Aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config)
        .getPrimitive(EventKeys.config, Aead::class.java)
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", now - 1_000, now + 3_600_000, 1, listOf("Bar")))
    private val repo = EventRepository(EventStore(null, aead), io = dispatcher) { now }
    private var secure = true
    private var left = 0
    private val savedNumbers = mutableListOf<Pair<EventId, String>>()
    private val writes = kotlinx.coroutines.CoroutineScope(dispatcher + kotlinx.coroutines.Job())
    private val vm by lazy { newViewModel() }

    private fun newViewModel() = ScanViewModel(
        repo,
        deviceSecure = { secure },
        saveWristNumber = { event, number -> savedNumbers += event to number },
        leaveEvent = { left++; repo.leave() },
        writes = writes,
    )

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun first_scan_wins_and_later_frames_are_ignored() = runTest(dispatcher) {
        vm.onScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)))
        vm.onScanned("garbage")
        runCurrent()
        vm.onScanned("garbage")
        runCurrent()
        assertTrue(vm.outcome.value is ScanOutcome.Joined)
        assertTrue(repo.mode.value is EventMode.Guest)
    }

    @Test
    fun team_code_without_screen_lock_is_refused() = runTest(dispatcher) {
        secure = false
        vm.onScanned(CodeFormat.encodeTeam(team))
        runCurrent()
        assertEquals(ScanOutcome.Refused(RefusalReason.NO_SCREEN_LOCK), vm.outcome.value)
    }

    @Test
    fun retry_allows_a_new_scan() = runTest(dispatcher) {
        vm.onScanned("garbage")
        runCurrent()
        vm.retry()
        assertNull(vm.outcome.value)
        vm.onScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)))
        runCurrent()
        assertTrue(vm.outcome.value is ScanOutcome.Joined)
    }

    @Test
    fun leaving_after_the_refusal_forgets_the_event_and_opens_the_scanner_again() = runTest(dispatcher) {
        val other = EventKeys.newEvent(EventInfo(EventId(2), "Other", now - 1_000, now + 3_600_000, 1, listOf("Bar")))
        vm.onScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)))
        runCurrent()
        vm.retry()
        vm.onScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(other)))
        runCurrent()
        assertEquals(ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE), vm.outcome.value)
        assertEquals(OfferedCode("Party", team = false), vm.activeEvent)

        vm.leaveAndRetry()
        runCurrent()

        assertEquals(1, left)
        assertEquals(EventMode.None, repo.mode.value)
        assertNull(vm.outcome.value)
    }

    @Test
    fun a_team_phone_in_guest_mode_still_holds_the_team_code_to_lose_on_leaving() = runTest(dispatcher) {
        repo.createEvent(team.event)
        repo.switchToGuest()
        runCurrent()

        assertTrue(repo.mode.value is EventMode.Guest)
        assertEquals(OfferedCode("Party", team = true), vm.activeEvent)
    }

    @Test
    fun success_feedback_is_given_once() = runTest(dispatcher) {
        vm.onScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)))
        runCurrent()
        assertTrue(vm.takeSuccessFeedback())
        assertEquals(false, vm.takeSuccessFeedback())
    }

    @Test
    fun hostile_payload_is_refused_as_invalid() = runTest(dispatcher) {
        val hostile = byteArrayOf(1, 2) + kotlin.random.Random(3).nextBytes(4_000)
        vm.onScanned("FLT1:" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(hostile))
        runCurrent()
        assertEquals(ScanOutcome.Refused(RefusalReason.INVALID_CODE), vm.outcome.value)
    }

    @Test
    fun a_screen_knows_whether_it_was_given_a_code() = runTest(dispatcher) {
        val untouched = newViewModel()

        vm.onScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)))

        assertEquals(false, untouched.hasCode)
        assertEquals(true, vm.hasCode)
    }

    @Test
    fun a_wristband_number_given_after_joining_is_saved_for_that_event_even_when_the_screen_closes() = runTest(dispatcher) {
        vm.onScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)))
        runCurrent()

        vm.onWristNumber("1234")
        vm.viewModelScope.cancel()
        runCurrent()

        assertEquals(listOf(EventId(1) to "1234"), savedNumbers)
    }

    @Test
    fun a_code_from_outside_the_app_is_only_joined_after_asking() = runTest(dispatcher) {
        vm.offer(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)))
        runCurrent()
        val asked = vm.offered.value
        val modeWhileAsking = repo.mode.value

        vm.join()
        runCurrent()

        assertEquals(OfferedCode("Party", team = false), asked)
        assertEquals(EventMode.None, modeWhileAsking)
        assertTrue(repo.mode.value is EventMode.Guest)
        assertNull(vm.offered.value)
    }

    @Test
    fun an_offered_team_code_says_it_makes_this_a_team_phone() = runTest(dispatcher) {
        vm.offer(CodeFormat.encodeTeam(team))

        assertEquals(OfferedCode("Party", team = true), vm.offered.value)
        assertEquals(true, vm.hasCode)
    }

    @Test
    fun an_offered_code_that_is_no_code_is_refused_without_asking() = runTest(dispatcher) {
        vm.offer("garbage")
        runCurrent()

        assertNull(vm.offered.value)
        assertEquals(ScanOutcome.Refused(RefusalReason.INVALID_CODE), vm.outcome.value)
    }

    @Test
    fun the_import_route_keeps_no_code_in_the_saved_back_stack() {
        val saved = fairylight.sunken.dev.nav.Route.ImportCode.serializer().descriptor.elementNames.toList()

        assertEquals(listOf("id"), saved)
    }
}
