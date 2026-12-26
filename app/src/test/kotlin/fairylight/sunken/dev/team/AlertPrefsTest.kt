package fairylight.sunken.dev.team

import fairylight.core.EventId
import fairylight.core.event.EventInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AlertPrefsTest {
    private val event = EventInfo(EventId(1), "Party", 0, 3_600_000, 1, listOf("Bar"))
    private val mine = AlertPrefs(sound = AlertSound.FULL_VOLUME, soundUri = "content://media/internal/audio/media/11")

    @Test
    fun without_rules_the_phones_own_choice_counts() {
        assertEquals(mine, mine.within(event))
        assertEquals(mine, mine.within(null))
    }

    @Test
    fun silent_alarms_only_vibrate() {
        assertEquals(AlertSound.VIBRATE_ONLY, mine.within(event.copy(silentAlarms = true)).sound)
    }

    @Test
    fun loud_alarms_ring_at_full_volume_even_in_silent_mode() {
        val quiet = AlertPrefs(ringWhenSilent = false, sound = AlertSound.ALARM_VOLUME)
        assertEquals(AlertPrefs(ringWhenSilent = true, sound = AlertSound.FULL_VOLUME), quiet.within(event.copy(loudAlarms = true)))
        assertEquals("silent wins over loud", AlertSound.VIBRATE_ONLY, quiet.within(event.copy(silentAlarms = true, loudAlarms = true)).sound)
    }

    @Test
    fun the_default_sound_rule_uses_the_apps_sound_and_keeps_the_volume_choice() {
        val ruled = mine.within(event.copy(defaultAlarmSound = true))
        assertEquals(null, ruled.soundUri)
        assertEquals(AlertSound.FULL_VOLUME, ruled.sound)
    }

    @Test
    fun an_escalation_rings_loud_even_in_silent_mode_unless_the_organizer_chose_silent_alarms() {
        val quiet = AlertPrefs(ringWhenSilent = false, sound = AlertSound.VIBRATE_ONLY)
        assertEquals(AlertPrefs(ringWhenSilent = true, sound = AlertSound.FULL_VOLUME, alwaysVibrate = true), quiet.escalatedWithin(event))
        assertEquals(AlertSound.VIBRATE_ONLY, quiet.escalatedWithin(event.copy(silentAlarms = true)).sound)
    }

    @Test
    fun the_organizer_can_make_every_phone_vibrate_but_not_stop_one_that_does() {
        assertEquals(true, mine.within(event.copy(alwaysVibrate = true)).vibratesAlways)
        assertEquals(true, mine.within(event.copy(alwaysVibrate = true, loudAlarms = true)).vibratesAlways)
        assertEquals(true, mine.copy(alwaysVibrate = true).within(event).vibratesAlways)
        assertEquals(false, mine.within(event).vibratesAlways)
    }

    @Test
    fun a_phone_that_only_vibrates_keeps_vibrating_when_the_event_or_an_escalation_makes_it_loud() {
        val quiet = AlertPrefs(sound = AlertSound.VIBRATE_ONLY)
        assertEquals(true, quiet.within(event.copy(loudAlarms = true)).vibratesAlways)
        assertEquals(true, quiet.escalatedWithin(event).vibratesAlways)
    }
}
