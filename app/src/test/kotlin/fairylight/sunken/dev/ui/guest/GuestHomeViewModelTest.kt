package fairylight.sunken.dev.ui.guest

import androidx.lifecycle.SavedStateHandle
import fairylight.core.AlertReply
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ReplyKind
import fairylight.core.WristNumber
import fairylight.core.followNode
import fairylight.core.EventId
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.HpkeWristOpener
import fairylight.sunken.dev.crypto.HpkeWristSealer
import fairylight.sunken.dev.crypto.WristNumberSealer
import fairylight.sunken.dev.haptics.ReplyHaptics
import fairylight.sunken.dev.ui.practice.PracticeWristSealer
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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
class GuestHomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var now = 0L
    private val clock = MonotonicClock { now }

    private class CountingHaptics : ReplyHaptics {
        var received = 0
        var coming = 0
        var resolved = 0
        override fun received() {
            received++
        }
        override fun coming() {
            coming++
        }
        override fun resolved() {
            resolved++
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private inner class Fixture(
        scope: TestScope,
        saved: SavedStateHandle = SavedStateHandle(),
        sealer: WristNumberSealer? = PracticeWristSealer,
        eventId: EventId? = EventId(7),
        zoneHint: fairylight.core.ZoneId? = null,
        savedNumber: () -> String? = { null },
        saveNumber: (suspend (EventId, String) -> Unit)? = null,
    ) {
        val air = InMemoryAir()
        val guest = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), scope.backgroundScope)
        val team = MeshNode(PeerId(2), air.radioFor(PeerId(2)), MeshStore(clock), scope.backgroundScope)
        val tracker = GuestAlertTracker(clock) { _, _ -> true }.also { scope.backgroundScope.followNode(it, guest) }
        val haptics = CountingHaptics()
        val atTeam = mutableListOf<fairylight.core.Envelope>()
        val vm: GuestHomeViewModel

        init {
            air.link(PeerId(1), PeerId(2))
            scope.backgroundScope.launch { team.delivered.collect { atTeam += it } }
            val caller = fairylight.sunken.dev.guest.GuestCaller(guest, tracker, { eventId }, { zoneHint }, savedWristNumber = { savedNumber()?.let { PracticeWristSealer to it } })
            vm = GuestHomeViewModel(guest, tracker, MutableStateFlow(sealer), MutableStateFlow(eventId), saved, haptics, zoneHint = { zoneHint }, caller = caller, saveWristNumber = saveNumber)
        }
    }

    @Test
    fun a_number_saved_ahead_counts_as_sent_with_every_call() = runTest(dispatcher) {
        val f = Fixture(this, savedNumber = { "17" })
        runCurrent()
        assertFalse("no call yet", f.vm.ui.value.wristNumberSent)
        f.vm.onBulbTriggered()
        runCurrent()
        assertTrue(f.vm.ui.value.wristNumberSent)
    }

    @Test
    fun a_number_sent_after_calling_is_kept_for_the_event_and_goes_with_the_next_call() = runTest(dispatcher) {
        var stored: Pair<EventId, String>? = null
        val f = Fixture(this, eventId = EventId(7), savedNumber = { stored?.second }, saveNumber = { event, number -> stored = event to number })
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        f.vm.onWristNumberSubmitted(" 0427 ")
        runCurrent()
        assertEquals(EventId(7) to "0427", stored)

        f.vm.onImOkay()
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        assertTrue("the next call asks no more", f.vm.ui.value.wristNumberSent)
    }

    @Test
    fun a_number_saved_after_calling_was_not_sent_with_that_call() = runTest(dispatcher) {
        var saved: String? = null
        val f = Fixture(this, savedNumber = { saved })
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        saved = "17"
        runCurrent()
        assertFalse(f.vm.ui.value.wristNumberSent)
    }

    @Test
    fun alert_carries_the_zone_of_the_strongest_anchor() = runTest(dispatcher) {
        val f = Fixture(this, eventId = EventId(7), zoneHint = fairylight.core.ZoneId(2))
        f.vm.onBulbTriggered()
        runCurrent()
        assertEquals(fairylight.core.ZoneId(2), (f.atTeam.single().body as GuestAlert).zone)
    }

    @Test
    fun im_okay_sends_a_cancel_only_this_phone_can_prove() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        val call = f.atTeam.single { it.body is GuestAlert }
        f.vm.onImOkay()
        runCurrent()
        val cancel = f.atTeam.single { it.body is fairylight.core.GuestCancel }.body as fairylight.core.GuestCancel
        assertEquals(call.id, cancel.alertId)
        assertTrue(fairylight.core.CancelProof.proves(call.id, cancel.secret))
        assertEquals(GuestPhase.IDLE, f.vm.ui.value.alert.phase)
    }

    @Test
    fun im_okay_takes_back_every_call_since_the_last_one() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        now += fairylight.core.GuestAlertTracker.RECEIVE_TIMEOUT_MILLIS
        f.tracker.tick()
        f.vm.onBulbTriggered()
        runCurrent()
        val calls = f.atTeam.filter { it.body is GuestAlert }.map { it.id }.toSet()
        assertEquals(2, calls.size)
        f.vm.onImOkay()
        runCurrent()
        assertEquals(calls, f.atTeam.mapNotNull { it.body as? fairylight.core.GuestCancel }.map { it.alertId }.toSet())
    }

    @Test
    fun a_wrist_number_counts_only_for_the_call_it_was_sent_with() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        f.vm.onWristNumberSubmitted("42")
        runCurrent()
        assertTrue(f.vm.ui.value.wristNumberSent)
        now += fairylight.core.GuestAlertTracker.RECEIVE_TIMEOUT_MILLIS
        f.tracker.tick()
        // Another call, e.g. from the lock-screen tile, which does not go through this screen.
        assertTrue(fairylight.sunken.dev.guest.GuestCaller(f.guest, f.tracker, { EventId(7) }, { null }).call())
        runCurrent()
        assertFalse(f.vm.ui.value.wristNumberSent)
    }

    @Test
    fun an_alert_in_the_tour_is_answered_by_the_simulated_team() = runTest(dispatcher) {
        val session = fairylight.core.practice.PracticeSession(backgroundScope) { testScheduler.currentTime }
        val vm = GuestHomeViewModel(session.guestNode, session.tracker, MutableStateFlow(PracticeWristSealer), MutableStateFlow(session.eventId), saved = null, haptics = CountingHaptics())
        runCurrent()

        vm.onBulbTriggered()
        testScheduler.advanceTimeBy(6_001)

        assertEquals(GuestPhase.COMING, vm.ui.value.alert.phase)
    }

    @Test
    fun trigger_sends_one_alert_and_enters_sent() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        assertEquals(GuestPhase.SENT, f.vm.ui.value.alert.phase)
        assertEquals(1, f.atTeam.count { it.body is GuestAlert })
    }

    @Test
    fun second_trigger_while_open_is_ignored() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        assertEquals(1, f.atTeam.count { it.body is GuestAlert })
    }

    @Test
    fun two_triggers_before_the_send_completes_send_one_alert() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        f.vm.onBulbTriggered()
        runCurrent()
        assertEquals(1, f.atTeam.count { it.body is GuestAlert })
    }

    @Test
    fun new_alert_allowed_once_someone_is_coming() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        val alertId = f.vm.ui.value.alert.alertId!!
        f.team.send(AlertReply(alertId, ReplyKind.COMING, byteArrayOf(1)), null)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        assertEquals(2, f.atTeam.count { it.body is GuestAlert })
    }

    @Test
    fun guest_can_call_again_once_fallback_shows() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        now += GuestAlertTracker.RECEIVE_TIMEOUT_MILLIS
        f.tracker.tick()
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        assertEquals(2, f.atTeam.count { it.body is GuestAlert })
    }

    @Test
    fun received_reply_vibrates_once() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        val alertId = f.vm.ui.value.alert.alertId!!
        f.team.send(AlertReply(alertId, ReplyKind.RECEIVED, byteArrayOf(1)), null)
        runCurrent()
        f.team.send(AlertReply(alertId, ReplyKind.RECEIVED, byteArrayOf(2)), null)
        runCurrent()
        assertEquals(1, f.haptics.received)
        f.team.send(AlertReply(alertId, ReplyKind.COMING, byteArrayOf(1)), null)
        runCurrent()
        assertEquals(1, f.haptics.coming)
    }

    @Test
    fun wrist_flag_survives_but_the_alert_is_left_to_the_app() = runTest(dispatcher) {
        val saved = SavedStateHandle()
        val first = Fixture(this, saved)
        runCurrent()
        first.vm.onBulbTriggered()
        runCurrent()
        first.vm.onWristNumberSubmitted("12")
        runCurrent()
        val tracker = GuestAlertTracker(clock) { _, _ -> true }
        val second = GuestHomeViewModel(first.guest, tracker, MutableStateFlow(PracticeWristSealer), MutableStateFlow(null), saved, CountingHaptics())
        runCurrent()
        assertEquals("the screen does not bring the call back", GuestPhase.IDLE, second.ui.value.alert.phase)
        // The app restores the open call (AppContainer); the number sent with it still counts.
        tracker.restore(first.tracker.state.value.alertId!!, GuestPhase.SENT, sentAtMillis = 0, receivedAtMillis = null)
        runCurrent()
        assertTrue(second.ui.value.wristNumberSent)
    }

    @Test
    fun wrist_number_sent_after_alert() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        f.vm.onWristNumberSubmitted(" 0427 ")
        runCurrent()
        val wrist = f.atTeam.map { it.body }.filterIsInstance<WristNumber>().single()
        assertEquals(f.vm.ui.value.alert.alertId, wrist.alertId)
        assertEquals("0427", wrist.ciphertext.decodeToString())
        assertTrue(f.vm.ui.value.wristNumberSent)
    }

    @Test
    fun alert_carries_event_id_when_code_active() = runTest(dispatcher) {
        val f = Fixture(this, eventId = EventId(7))
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        assertEquals(EventId(7), f.atTeam.single { it.body is GuestAlert }.eventId)
    }

    @Test
    fun wrist_number_is_sealed_for_the_team() = runTest(dispatcher) {
        val team = EventKeys.newEvent(EventInfo(EventId(7), "P", 0, 1_000, 1, listOf("Bar")))
        val f = Fixture(this, sealer = HpkeWristSealer(EventKeys.entranceFor(team)), eventId = EventId(7))
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        f.vm.onWristNumberSubmitted("0427")
        runCurrent()
        val wrist = f.atTeam.map { it.body }.filterIsInstance<WristNumber>().single()
        assertFalse(wrist.ciphertext.decodeToString().contains("0427"))
        assertEquals("0427", HpkeWristOpener(team).open(wrist.alertId, wrist.ciphertext))
    }

    @Test
    fun without_code_wrist_number_cannot_be_added() = runTest(dispatcher) {
        val f = Fixture(this, sealer = null)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        assertFalse(f.vm.ui.value.canAddWristNumber)
        f.vm.onWristNumberSubmitted("12")
        runCurrent()
        assertTrue(f.atTeam.none { it.body is WristNumber })
    }

    @Test
    fun blank_wrist_number_is_not_sent() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onBulbTriggered()
        runCurrent()
        f.vm.onWristNumberSubmitted("   ")
        runCurrent()
        assertTrue(f.atTeam.none { it.body is WristNumber })
    }

    @Test
    fun wrist_number_without_alert_is_ignored() = runTest(dispatcher) {
        val f = Fixture(this)
        runCurrent()
        f.vm.onWristNumberSubmitted("12")
        runCurrent()
        assertTrue(f.atTeam.isEmpty())
    }

    @Suppress("unused")
    private val unusedId = MessageId(0)
}
