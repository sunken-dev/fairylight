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
import fairylight.sunken.dev.team.RingingHow
import fairylight.sunken.dev.team.RingingState
import fairylight.sunken.dev.wifi.AwareSessions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugSectionsTest {
    private val wall = 1_000_000_000_000L
    private val hour = 3_600_000L
    private val event = EventInfo(
        EventId(0x1234abcd), "Secret Garden Party", wall - hour, wall + 5 * hour + 5 * 60_000, 3, listOf("Bar", "Dancefloor", "Garden"),
        missingPersons = false, loudAlarms = true, heartbeatMinutes = 3, helpPoint = ZoneId(0),
    )
    private val team = EventKeys.newEvent(event)
    private val guest = EventMode.Guest(EventKeys.entranceFor(team))

    private fun facts(mode: EventMode = guest, teamFacts: TeamFacts? = null, anchorZone: ZoneId? = null) = DebugFacts(
        wallNow = wall,
        device = DeviceFacts("Google", "Pixel 7", "16", 36, "0.3.0 (12)"),
        mode = mode,
        anchorZone = anchorZone,
        serviceRunning = true,
        service = ServicePrefs(switchedOffUntil = null, lastHeartbeatWall = wall - 90_000, lastHeartbeatBoot = 1, serviceExpected = true),
        setup = SetupFacts(
            status = SetupStatus(emptyList(), bluetoothOn = true, locationOn = true, batteryUnrestricted = false, vendorStepNeeded = false),
            permissions = mapOf("android.permission.BLUETOOTH_SCAN" to true, "android.permission.NEARBY_WIFI_DEVICES" to false),
            vendor = VendorFamily.SAMSUNG,
            setupDone = true,
            vendorStepConfirmed = true,
            uwbPermissionAsked = false,
            wifiPermissionAsked = null,
        ),
        bluetooth = BluetoothFacts(RadioState(running = true, bluetoothOn = true, canAdvertise = true, lastError = "scan failed at 00:11:22:33:44:55"), 2, fastScan = false, phonesInRange = 4, storedMessages = 17, digest = 0xbeef),
        wifi = WifiFacts(supported = true, setting = true, runner = "running", sessions = AwareSessions(attached = true, publishing = true, subscribing = false), stats = AwareStats(running = true, neighbours = 2, framesSent = 15, framesReceived = 9, framesFailed = 3, pullsFailed = 1, transfersDropped = 4)),
        nfc = NfcFacts(hardware = true, on = false, cardEmulation = true),
        uwb = UwbFacts(hardware = false, permission = false, beingFound = false),
        power = PowerFacts(batteryPercent = 54, charging = false, powerSave = true, deviceIdle = false, standbyBucket = 10, backgroundRestricted = false),
        alarm = AlarmFacts(
            prefs = AlertPrefs(sound = AlertSound.ALARM_VOLUME, soundUri = "content://media/internal/audio/media/11"),
            ringing = RingingState(RingingHow.NOTIFICATION_SOUND, audioFocusGranted = false),
            alarmVolume = 3,
            alarmVolumeMax = 7,
            ringerMode = AudioManager.RINGER_MODE_VIBRATE,
            interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALARMS,
            notificationsAllowed = true,
            channels = mapOf("alerts_app_sound" to NotificationManager.IMPORTANCE_HIGH, "alert_ringing" to NotificationManager.IMPORTANCE_LOW),
        ),
        team = teamFacts,
    )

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
        assertEquals("3", event["version"])
        assertEquals("1h 00m ago", event["created"])
        assertEquals("in 5h 05m", event["ends"])
        assertEquals("3", event["zones"])
        assertEquals("zone 0", event["help point"])
        assertEquals("yes", event["messages to guests"])
        assertEquals("wrist number", event["guests give"])
        listOf("missing persons", "team chat", "loud alarms", "heartbeat").forEach { assertNull(it, event[it]) }
        assertEquals("guest", sections.lines(DebugTopic.APP)["role"])
        assertFalse(sections.all(), "muted here" in sections.all() || "silenced here" in sections.all())
    }

    @Test
    fun a_team_phone_shows_the_team_options_and_what_it_muted() {
        val sections = debugSections(facts(mode = EventMode.Team(team), teamFacts = TeamFacts(mutedFor = listOf(42_000, 50_000), silenced = 1)))
        val event = sections.lines(DebugTopic.EVENT)
        val alarm = sections.lines(DebugTopic.ALARM)

        assertEquals("team", sections.lines(DebugTopic.APP)["role"])
        assertEquals("no", event["missing persons"])
        assertEquals("yes", event["loud alarms"])
        assertEquals("every 3 min", event["heartbeat"])
        assertEquals("2, next ends in 42s", alarm["muted here"])
        assertEquals("1", alarm["silenced here"])
        assertEquals("full volume · chosen sound · ring when silent yes", alarm["with the event's rules"])
    }

    @Test
    fun the_role_tells_an_anchor_and_a_team_phone_in_guest_mode() {
        assertEquals("anchor (zone 2)", debugSections(facts(mode = EventMode.Team(team), anchorZone = ZoneId(2))).lines(DebugTopic.APP)["role"])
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

        assertEquals("alarm volume · chosen sound · ring when silent yes", alarm["setting"])
        assertEquals("notification sound", alarm["ringing"])
        assertEquals("refused", alarm["audio focus"])
        assertEquals("3 of 7", alarm["alarm volume"])
        assertEquals("vibrate", alarm["ringer mode"])
        assertEquals("alarms only", alarm["do not disturb"])
        assertEquals("alert_ringing low, alerts_app_sound high", alarm["ringing channels"])
    }

    @Test
    fun the_radios_and_the_setup_are_shown_with_their_counters() {
        val sections = debugSections(facts())
        val wifi = sections.lines(DebugTopic.WIFI)
        val bluetooth = sections.lines(DebugTopic.BLUETOOTH)
        val setup = sections.lines(DebugTopic.SETUP)

        assertEquals(listOf("yes", "on", "running", "yes", "yes", "no", "yes", "2", "15", "9", "3", "1", "4"), wifi.values.toList())
        assertEquals("4", bluetooth["phones in range"])
        assertEquals("0000beef", bluetooth["digest"])
        assertEquals("scan failed at <address>", bluetooth["last error"])
        assertEquals("no", setup["NEARBY_WIFI_DEVICES"])
        assertEquals("battery", setup["next setup step"])
        assertEquals("yes", setup["maker's battery step confirmed"])
        assertEquals("unknown", setup["Wi-Fi permission asked"])
        assertEquals("active", sections.lines(DebugTopic.POWER)["standby bucket"])
        assertEquals("1m 30s ago", sections.lines(DebugTopic.APP)["last service heartbeat"])
    }

    @Test
    fun durations_are_short_and_readable() {
        assertEquals("in 59s", relative(59_999))
        assertEquals("2m 05s ago", relative(-125_000))
        assertEquals("in 26h 00m", relative(26 * hour))
        assertTrue(duration(0) == "0s")
    }
}
