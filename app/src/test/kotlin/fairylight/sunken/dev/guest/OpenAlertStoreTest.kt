package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OpenAlertStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = OpenAlertStore(tmp.root.resolve("open-alert"))
    private val saved = OpenAlert(MessageId(-7), GuestPhase.RECEIVED, sentAt = 1_000, receivedAt = 2_000, boot = 3)

    @Test
    fun round_trip_and_clear() {
        store().save(saved)
        assertEquals(saved, store().load())
        store().clear()
        assertNull(store().load())
    }

    @Test
    fun corrupted_file_is_ignored() {
        tmp.root.resolve("open-alert").writeText("garbage")
        assertNull(store().load())
    }

    @Test
    fun restore_in_the_same_boot_keeps_timers() {
        var now = 2_500L
        val tracker = GuestAlertTracker(MonotonicClock { now }, verifier = null)
        restoreOpenAlert(tracker, saved, currentBoot = 3)
        assertEquals(GuestPhase.RECEIVED, tracker.state.value.phase)
        assertFalse(tracker.state.value.showFallback)
        now = 2_000 + GuestAlertTracker.COMING_TIMEOUT_MILLIS
        tracker.tick()
        assertTrue(tracker.state.value.showFallback)
    }

    @Test
    fun restore_after_a_reboot_shows_the_fallback_at_once() {
        val tracker = GuestAlertTracker(MonotonicClock { 50_000L }, verifier = null)
        restoreOpenAlert(tracker, saved, currentBoot = 4)
        assertEquals(GuestPhase.RECEIVED, tracker.state.value.phase)
        assertTrue(tracker.state.value.showFallback)
    }

    @Test
    fun state_to_save_only_for_open_alerts() {
        assertNull(openAlertOf(fairylight.core.GuestAlertState(), boot = 1))
        val state = fairylight.core.GuestAlertState(phase = GuestPhase.SENT, alertId = MessageId(1), sentAtMillis = 5)
        assertEquals(OpenAlert(MessageId(1), GuestPhase.SENT, 5, null, 1), openAlertOf(state, boot = 1))
    }
}
