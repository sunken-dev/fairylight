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

/** A populated phone state for the debug screen tests, full of things that must never leave it. */
internal object DebugSample {
    val wall = 1_000_000_000_000L
    val hour = 3_600_000L
    val event = EventInfo(
        EventId(0x1234abcd), "Secret Garden Party", wall - hour, wall + 5 * hour + 5 * 60_000, 3, listOf("Bar", "Dancefloor", "Garden"),
        missingPersons = false, loudAlarms = true, heartbeatMinutes = 3, helpPoint = ZoneId(0),
    )
    val team = EventKeys.newEvent(event)
    val guest = EventMode.Guest(EventKeys.entranceFor(team))

    fun facts(mode: EventMode = guest, teamFacts: TeamFacts? = null, anchorZone: ZoneId? = null) = DebugFacts(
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
            ringing = RingingState(RingingHow.NOTIFICATION_SOUND, audioFocus = AudioFocus.REFUSED),
            alarmVolume = 3,
            alarmVolumeMax = 7,
            ringerMode = AudioManager.RINGER_MODE_VIBRATE,
            interruptionFilter = NotificationManager.INTERRUPTION_FILTER_ALARMS,
            notificationsAllowed = true,
            channels = mapOf("alerts_app_sound" to NotificationManager.IMPORTANCE_HIGH, "alert_ringing" to NotificationManager.IMPORTANCE_LOW),
        ),
        team = teamFacts,
    )
}
