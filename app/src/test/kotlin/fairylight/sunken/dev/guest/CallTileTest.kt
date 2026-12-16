package fairylight.sunken.dev.guest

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

    @Test
    fun the_tile_says_what_a_tap_does_or_how_the_call_is_going() {
        assertEquals(R.string.tile_no_code, CallTile.subtitle(TileMode.NO_CODE, GuestPhase.IDLE, armed = false))
        assertEquals(R.string.tile_team, CallTile.subtitle(TileMode.TEAM, GuestPhase.IDLE, armed = false))
        assertEquals(R.string.tile_ready, CallTile.subtitle(TileMode.READY, GuestPhase.IDLE, armed = false))
        assertEquals(R.string.tile_armed, CallTile.subtitle(TileMode.READY, GuestPhase.IDLE, armed = true))
        assertEquals(R.string.guest_state_received, CallTile.subtitle(TileMode.READY, GuestPhase.RECEIVED, armed = false))
        assertEquals(R.string.guest_state_coming, CallTile.subtitle(TileMode.READY, GuestPhase.COMING, armed = false))
    }
}
