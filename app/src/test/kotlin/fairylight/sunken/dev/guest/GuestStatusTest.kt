package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.ui.guest.StatusTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuestStatusTest {
    private fun status(phase: GuestPhase, noPeers: Boolean = false, late: Boolean = false, setup: SetupStep = SetupStep.READY) =
        GuestStatus.of(setup, GuestAlertState(phase = phase, noPeersNearby = noPeers, showFallback = late))

    @Test
    fun without_an_alert_there_is_no_status() {
        assertNull(status(GuestPhase.IDLE, noPeers = true, setup = SetupStep.BLUETOOTH))
    }

    @Test
    fun an_alert_on_its_way_says_how_far_it_is() {
        assertEquals(GuestStatus(R.string.guest_state_sent, StatusTone.PROGRESS, detail = R.string.guest_state_waiting), status(GuestPhase.SENT))
        assertEquals(GuestStatus(R.string.guest_state_received, StatusTone.PROGRESS), status(GuestPhase.RECEIVED))
        assertEquals(GuestStatus(R.string.guest_state_coming, StatusTone.GOOD), status(GuestPhase.COMING))
    }

    @Test
    fun an_alert_that_may_not_get_through_never_says_sent_but_where_to_go() {
        val unreachable = GuestStatus(R.string.guest_unreachable, StatusTone.WARNING, goForHelp = true)

        assertEquals(unreachable, status(GuestPhase.SENT, noPeers = true))
        assertEquals(unreachable, status(GuestPhase.SENT, noPeers = true, late = true))
        for (setup in listOf(SetupStep.PERMISSIONS, SetupStep.LOCATION, SetupStep.BLUETOOTH)) {
            assertEquals("$setup", unreachable, status(GuestPhase.SENT, setup = setup))
            assertEquals("$setup", unreachable, status(GuestPhase.SENT, late = true, setup = setup))
        }
    }

    @Test
    fun a_wait_that_takes_too_long_says_where_to_go() {
        assertEquals(GuestStatus(R.string.guest_fallback, StatusTone.WARNING, goForHelp = true), status(GuestPhase.SENT, late = true))
        assertEquals(GuestStatus(R.string.guest_nobody_coming, StatusTone.WARNING, goForHelp = true), status(GuestPhase.RECEIVED, late = true))
    }

    @Test
    fun what_the_team_answered_stays_when_the_connection_or_bluetooth_goes_away() {
        assertEquals(R.string.guest_state_received, status(GuestPhase.RECEIVED, noPeers = true)?.text)
        assertEquals(R.string.guest_state_coming, status(GuestPhase.COMING, noPeers = true, setup = SetupStep.BLUETOOTH)?.text)
    }

    @Test
    fun a_battery_hint_does_not_change_the_status() {
        assertEquals(status(GuestPhase.SENT), status(GuestPhase.SENT, setup = SetupStep.BATTERY))
    }

    @Test
    fun a_resolved_alert_says_who_ended_it_and_that_help_is_still_there() {
        val resolved = GuestStatus(R.string.guest_state_resolved, StatusTone.INFO, detail = R.string.guest_resolved_detail)

        assertEquals(resolved, status(GuestPhase.RESOLVED))
        assertEquals(resolved, status(GuestPhase.RESOLVED, noPeers = true))
    }
}
