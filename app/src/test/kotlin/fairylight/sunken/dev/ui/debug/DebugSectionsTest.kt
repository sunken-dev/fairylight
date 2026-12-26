package fairylight.sunken.dev.ui.debug

import android.app.NotificationManager
import android.media.AudioManager
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.aware.AwareStats
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.ble.RadioState
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.settings.ServicePrefs
import fairylight.sunken.dev.setup.SetupStatus
import fairylight.sunken.dev.setup.VendorFamily
import fairylight.sunken.dev.team.AlertPrefs
import fairylight.sunken.dev.team.AlertSound
import fairylight.sunken.dev.team.AudioFocus
import fairylight.sunken.dev.team.RingingHow
import fairylight.sunken.dev.team.RingingState
import fairylight.sunken.dev.wifi.AwareSessions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import fairylight.sunken.dev.crypto.TeamBeacons
import org.junit.Test

class DebugSectionsTest {
    private val wall = DebugSample.wall
    private val hour = DebugSample.hour
    private val team = DebugSample.team
    private val guest = DebugSample.guest

    private fun facts(mode: EventMode = guest, teamFacts: TeamFacts? = null) = DebugSample.facts(mode, teamFacts)

    private fun List<DebugSection>.lines(topic: DebugTopic): Map<String, String> = single { it.topic == topic }.lines.associate { it.name to it.value }

    private fun List<DebugSection>.all(): String = flatMap { it.lines }.joinToString("\n")

    @Test
    fun every_part_is_shown_in_order() {
        assertEquals(DebugTopic.entries, debugSections(facts()).map { it.topic })
    }

    @Test
    fun a_guest_phone_shows_the_events_guest_options_but_no_team_state() {
        val sections = debugSections(facts(mode = guest, teamFacts = null))
        val event = sections.lines(DebugTopic.EVENT)

        assertEquals("abcd", event["event id"])
        assertEquals("in 5h 05m", event["ends"])
        assertEquals("3", event["zones"])
        assertEquals("zone 0", event["help point"])
        assertEquals("yes", event["messages to guests"])
        assertEquals("wrist number", event["guests give"])
        listOf("version", "created", "missing persons", "team chat", "loud alarms", "heartbeat").forEach { assertNull(it, event[it]) }
        assertEquals("guest", sections.lines(DebugTopic.APP)["role"])
        assertFalse(sections.all(), "muted here" in sections.all() || "silenced here" in sections.all())
    }

    @Test
    fun a_team_phone_shows_the_team_options_and_what_it_muted() {
        val sections = debugSections(facts(mode = EventMode.Team(team), teamFacts = TeamFacts(mutedFor = listOf(42_000, 50_000), silenced = 1)))
        val event = sections.lines(DebugTopic.EVENT)
        val alarm = sections.lines(DebugTopic.ALARM)

        assertEquals("team", sections.lines(DebugTopic.APP)["role"])
        assertEquals("3", event["version"])
        assertEquals("1h 00m ago", event["created"])
        assertEquals("no", event["missing persons"])
        assertEquals("yes", event["loud alarms"])
        assertEquals("every 3 min", event["heartbeat"])
        assertEquals("2, next ends in 42s", alarm["muted here"])
        assertEquals("1", alarm["silenced here"])
        assertEquals("full volume · chosen sound · ring when silent yes · always vibrate no", alarm["with the event's rules"])
    }

    @Test
    fun the_role_tells_a_beacon_and_a_team_phone_in_guest_mode() {
        assertEquals("beacon (zone 2)", debugSections(facts(mode = EventMode.Beacon(TeamBeacons(team).newBeacon(ZoneId(2), wall)))).lines(DebugTopic.APP)["role"])
        assertEquals("guest (team code kept)", debugSections(facts(mode = EventMode.Guest(guest.entrance, keptTeam = team))).lines(DebugTopic.APP)["role"])
        assertEquals("event: none", debugSections(facts(mode = EventMode.None)).single { it.topic == DebugTopic.EVENT }.lines.single().toString())
    }

    @Test
    fun no_names_keys_or_addresses_are_shown() {
        val text = debugSections(facts(mode = EventMode.Team(team), teamFacts = TeamFacts(emptyList(), 0))).all()

        listOf("Secret Garden Party", "Dancefloor", "Garden", "1234abcd", "00:11:22:33:44:55", "content://").forEach { assertFalse(it, it in text) }
        listOf(team.teamKey, team.signingKey, team.wristPrivateKey).forEach { key ->
            assertFalse(java.util.Base64.getEncoder().encodeToString(key) in text)
        }
    }

    @Test
    fun the_alarm_part_tells_how_it_rings_and_the_phones_sound_state() {
        val alarm = debugSections(facts()).lines(DebugTopic.ALARM)

        assertEquals("alarm volume · chosen sound · ring when silent yes · always vibrate no", alarm["setting"])
        assertEquals("notification sound", alarm["ringing"])
        assertEquals("refused", alarm["audio focus"])
        assertEquals("3 of 7", alarm["alarm volume"])
        assertEquals("vibrate", alarm["ringer mode"])
        assertEquals("alarms only", alarm["do not disturb"])
        assertEquals("alert_ringing low, alerts_app_sound high", alarm["ringing channels"])
    }

    @Test
    fun the_alarm_part_tells_when_audio_focus_was_granted_but_nothing_played() {
        val sample = facts()
        val ringing = RingingState(RingingHow.NOTIFICATION_SOUND, audioFocus = AudioFocus.GRANTED_NOTHING_PLAYED)
        val alarm = debugSections(sample.copy(alarm = sample.alarm.copy(ringing = ringing))).lines(DebugTopic.ALARM)
        assertEquals("granted, nothing played", alarm["audio focus"])
    }

    @Test
    fun the_radios_and_the_setup_are_shown_with_their_counters() {
        val sections = debugSections(facts())
        val wifi = sections.lines(DebugTopic.WIFI)
        val bluetooth = sections.lines(DebugTopic.BLUETOOTH)
        val setup = sections.lines(DebugTopic.SETUP)

        assertEquals(listOf("yes", "on", "running", "yes", "yes", "no", "yes", "2", "15", "9", "3", "1", "4"), wifi.values.toList())
        assertEquals("4", bluetooth["devices in range"])
        assertEquals("0000beef", bluetooth["digest"])
        assertEquals("scan failed at <address>", bluetooth["last error"])
        assertEquals("no", setup["NEARBY_WIFI_DEVICES"])
        assertEquals("battery", setup["next setup step"])
        assertEquals("yes", setup["maker's battery step confirmed"])
        assertEquals("unknown", setup["Wi-Fi permission asked"])
        assertEquals("yes", setup["bluetooth on (setup check)"])
        assertEquals("active", sections.lines(DebugTopic.POWER)["standby bucket"])
        assertEquals("1m 30s ago", sections.lines(DebugTopic.APP)["last service heartbeat"])
    }

    @Test
    fun a_phone_without_wifi_aware_shows_only_that_and_the_state() {
        val base = facts()
        val without = base.copy(wifi = base.wifi.copy(supported = false, runner = "not supported"))

        assertEquals(
            mapOf("Wi-Fi Aware on this phone" to "no", "range extender setting" to "not offered", "state" to "not supported"),
            debugSections(without).lines(DebugTopic.WIFI),
        )
    }

    @Test
    fun durations_are_short_and_readable() {
        assertEquals("in 59s", relative(59_999))
        assertEquals("2m 05s ago", relative(-125_000))
        assertEquals("in 26h 00m", relative(26 * hour))
        assertTrue(duration(0) == "0s")
    }
}
