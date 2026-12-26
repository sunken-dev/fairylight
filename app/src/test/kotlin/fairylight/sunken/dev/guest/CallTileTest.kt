package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.setup.SetupStep
import org.junit.Assert.assertEquals
import org.junit.Test

class CallTileTest {
    @Test
    fun a_tap_on_a_guest_phone_opens_the_call_screen_and_does_nothing_elsewhere() {
        assertEquals(TapResult.OPEN, CallTile.onTap(TileMode.READY))
        assertEquals(TapResult.NOTHING, CallTile.onTap(TileMode.NO_CODE))
        assertEquals(TapResult.NOTHING, CallTile.onTap(TileMode.TEAM))
        assertEquals(TapResult.NOTHING, CallTile.onTap(TileMode.BEACON))
    }

    @Test
    fun guest_phones_can_call_team_phones_cannot_and_without_an_event_there_is_no_call() {
        val entrance = fairylight.core.event.EntranceCode(fairylight.core.event.EventInfo(fairylight.core.EventId(1), "Party", 0, 1, 1, listOf("Bar")), byteArrayOf(1), byteArrayOf(1))
        val team = fairylight.sunken.dev.crypto.EventKeys.newEvent(entrance.event)

        val modes = listOf(EventMode.Guest(entrance), EventMode.Team(team), EventMode.Beacon(fairylight.sunken.dev.crypto.TeamBeacons(team).newBeacon(fairylight.core.ZoneId(0), 0)), EventMode.None).map(CallTile::modeOf)

        assertEquals(listOf(TileMode.READY, TileMode.TEAM, TileMode.BEACON, TileMode.NO_CODE), modes)
    }

    private fun says(mode: TileMode = TileMode.READY, phase: GuestPhase = GuestPhase.IDLE, fallback: Boolean = false, noPeers: Boolean = false, radio: Boolean = true) =
        CallTile.subtitle(mode, GuestAlertState(phase = phase, showFallback = fallback, noPeersNearby = noPeers), radioRunning = radio)

    @Test
    fun the_tile_says_what_a_tap_does_or_how_the_call_is_going() {
        assertEquals(R.string.tile_no_code, says(mode = TileMode.NO_CODE))
        assertEquals(R.string.tile_team, says(mode = TileMode.TEAM))
        assertEquals(R.string.tile_beacon, says(mode = TileMode.BEACON))
        assertEquals(R.string.tile_ready, says())
        assertEquals(R.string.tile_sent, says(phase = GuestPhase.SENT))
        assertEquals(R.string.tile_received, says(phase = GuestPhase.RECEIVED))
        assertEquals(R.string.tile_coming, says(phase = GuestPhase.COMING))
    }

    @Test
    fun the_tile_passes_on_the_warnings_of_the_guest_home() {
        assertEquals(R.string.tile_no_answer, says(phase = GuestPhase.SENT, fallback = true))
        assertEquals(R.string.tile_no_connection, says(phase = GuestPhase.SENT, noPeers = true))
    }

    @Test
    fun not_reachable_and_no_answer_are_said_together() {
        val said = says(phase = GuestPhase.SENT, noPeers = true, fallback = true)

        assertEquals(R.string.tile_no_connection_no_answer, said)
    }

    @Test
    fun a_call_without_a_running_radio_says_to_open_the_app() {
        assertEquals(R.string.tile_open_app, says(phase = GuestPhase.SENT, radio = false))
        assertEquals("before a call the radio does not matter", R.string.tile_ready, says(radio = false))
        assertEquals("once the team has the call nothing needs sending", R.string.tile_received, says(phase = GuestPhase.RECEIVED, radio = false))
        assertEquals(R.string.tile_coming, says(phase = GuestPhase.COMING, radio = false))
    }

    private fun lockScreen(phase: GuestPhase = GuestPhase.IDLE, setup: SetupStep = SetupStep.READY, fallback: Boolean = false, noPeers: Boolean = false, radio: Boolean = true) =
        CallTile.lockScreenStatus(GuestAlertState(phase = phase, showFallback = fallback, noPeersNearby = noPeers), radioRunning = radio, setup = setup)

    @Test
    fun the_lock_screen_shows_the_tiles_status_while_the_setup_is_fine() {
        assertEquals(emptyList<Int>(), lockScreen())
        assertEquals(listOf(R.string.tile_open_app), lockScreen(phase = GuestPhase.SENT, radio = false))
        assertEquals(listOf(R.string.tile_no_connection_no_answer), lockScreen(phase = GuestPhase.SENT, noPeers = true, fallback = true))
        assertEquals("a battery hint is for the app", listOf(R.string.tile_sent), lockScreen(phase = GuestPhase.SENT, setup = SetupStep.BATTERY))
    }

    @Test
    fun a_setup_problem_that_stops_calls_is_named_with_what_to_do_from_the_lock_screen() {
        assertEquals(listOf(R.string.lock_bluetooth), lockScreen(setup = SetupStep.BLUETOOTH))
        assertEquals(listOf(R.string.lock_not_sent, R.string.lock_location), lockScreen(phase = GuestPhase.SENT, setup = SetupStep.LOCATION, radio = false, noPeers = true))
        assertEquals(listOf(R.string.tile_no_answer, R.string.lock_permissions), lockScreen(phase = GuestPhase.SENT, setup = SetupStep.PERMISSIONS, fallback = true, noPeers = true))
        assertEquals(listOf(R.string.tile_coming, R.string.lock_bluetooth), lockScreen(phase = GuestPhase.COMING, setup = SetupStep.BLUETOOTH))
    }

    @Test
    fun the_sent_vibration_differs_from_the_replies() {
        val replies = listOf(fairylight.sunken.dev.haptics.VibratorReplyHaptics.RECEIVED, fairylight.sunken.dev.haptics.VibratorReplyHaptics.COMING)
        replies.forEach { org.junit.Assert.assertFalse(it.contentEquals(fairylight.sunken.dev.haptics.SentHaptics.SENT)) }
    }

    @Test
    fun a_resolved_alert_says_so_also_without_a_connection() {
        assertEquals(R.string.tile_resolved, says(phase = GuestPhase.RESOLVED))
        assertEquals(R.string.tile_resolved, says(phase = GuestPhase.RESOLVED, noPeers = true))
        assertEquals(listOf(R.string.tile_resolved), lockScreen(phase = GuestPhase.RESOLVED))
    }
}
