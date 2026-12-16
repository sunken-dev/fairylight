package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import org.junit.Assert.assertEquals
import org.junit.Test

class CallTileTest {
    private fun tap(mode: TileMode = TileMode.READY, callOpen: Boolean = false, armedUntil: Long? = null, now: Long = 10_000) =
        CallTile.onTap(mode, callOpen, armedUntil, now)

    @Test
    fun the_first_tap_arms_and_a_second_within_four_seconds_calls() {
        assertEquals(TapResult.ARM, tap())
        assertEquals(TapResult.CALL, tap(armedUntil = 10_000 + CallTile.ARM_MILLIS, now = 10_000 + CallTile.ARM_MILLIS))
    }

    @Test
    fun after_four_seconds_a_tap_only_arms_again() {
        assertEquals(TapResult.ARM, tap(armedUntil = 10_000, now = 10_001))
    }

    @Test
    fun without_a_guest_code_or_on_a_team_phone_a_tap_does_nothing() {
        assertEquals(TapResult.NOTHING, tap(mode = TileMode.NO_CODE, armedUntil = 20_000))
        assertEquals(TapResult.NOTHING, tap(mode = TileMode.TEAM, armedUntil = 20_000))
    }

    @Test
    fun while_a_call_waits_for_the_team_a_tap_does_nothing() {
        assertEquals(TapResult.NOTHING, tap(callOpen = true, armedUntil = 20_000))
    }

    private fun says(mode: TileMode = TileMode.READY, phase: GuestPhase = GuestPhase.IDLE, armed: Boolean = false, fallback: Boolean = false, noPeers: Boolean = false, radio: Boolean = true) =
        CallTile.subtitle(mode, GuestAlertState(phase = phase, showFallback = fallback, noPeersNearby = noPeers), armed, radioRunning = radio)

    @Test
    fun the_tile_says_what_a_tap_does_or_how_the_call_is_going() {
        assertEquals(R.string.tile_no_code, says(mode = TileMode.NO_CODE))
        assertEquals(R.string.tile_team, says(mode = TileMode.TEAM))
        assertEquals(R.string.tile_ready, says())
        assertEquals(R.string.tile_armed, says(armed = true))
        assertEquals(R.string.tile_sent, says(phase = GuestPhase.SENT))
        assertEquals(R.string.tile_received, says(phase = GuestPhase.RECEIVED))
        assertEquals(R.string.guest_state_coming, says(phase = GuestPhase.COMING))
    }

    @Test
    fun the_tile_passes_on_the_warnings_of_the_guest_home() {
        assertEquals(R.string.tile_no_answer, says(phase = GuestPhase.SENT, fallback = true))
        assertEquals(R.string.tile_no_phone, says(phase = GuestPhase.SENT, noPeers = true))
    }

    @Test
    fun a_call_without_a_running_radio_says_to_open_the_app() {
        assertEquals(R.string.tile_open_app, says(phase = GuestPhase.SENT, radio = false))
        assertEquals("before a call the radio does not matter", R.string.tile_ready, says(radio = false))
        assertEquals("once the team has the call nothing needs sending", R.string.tile_received, says(phase = GuestPhase.RECEIVED, radio = false))
        assertEquals(R.string.guest_state_coming, says(phase = GuestPhase.COMING, radio = false))
    }

    @Test
    fun the_sent_vibration_differs_from_the_replies() {
        val replies = listOf(fairylight.sunken.dev.haptics.VibratorReplyHaptics.RECEIVED, fairylight.sunken.dev.haptics.VibratorReplyHaptics.COMING)
        replies.forEach { org.junit.Assert.assertFalse(it.contentEquals(fairylight.sunken.dev.haptics.TileHaptics.SENT)) }
    }
}
