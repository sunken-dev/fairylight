package fairylight.sunken.dev.ui.debug

import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.media.AudioManager
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import fairylight.core.ZoneId
import fairylight.core.aware.AwareStats
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ble.RadioState
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.event
import fairylight.sunken.dev.service.Redaction
import fairylight.sunken.dev.settings.ServicePrefs
import fairylight.sunken.dev.setup.SetupStatus
import fairylight.sunken.dev.setup.VendorFamily
import fairylight.sunken.dev.setup.nextStep
import fairylight.sunken.dev.team.AlertPrefs
import fairylight.sunken.dev.team.AudioFocus
import fairylight.sunken.dev.team.RingingState
import fairylight.sunken.dev.wifi.AwareSessions

/** The parts of the debug screen, in order, each under a translated heading. */
enum class DebugTopic(@param:StringRes val title: Int) {
    DEVICE(R.string.debug_device),
    APP(R.string.debug_app),
    EVENT(R.string.debug_event),
    SETUP(R.string.debug_setup),
    BLUETOOTH(R.string.debug_bluetooth),
    WIFI(R.string.debug_wifi),
    NFC(R.string.debug_nfc),
    UWB(R.string.debug_uwb),
    POWER(R.string.debug_power),
    ALARM(R.string.debug_alarm),
}

/** One technical value, shown as "name: value"; names and values are not translated. */
@Immutable
data class DebugLine(val name: String, val value: String) {
    override fun toString(): String = "$name: $value"
}

/** Immutable, so the screen redraws a section only when its lines changed. */
@Immutable
data class DebugSection(val topic: DebugTopic, val lines: List<DebugLine>)

/** This phone's technical state as the debug screen shows it; [debugSections] turns it into lines. */
data class DebugFacts(
    /** Wall-clock epoch milliseconds the other times are told relative to. */
    val wallNow: Long,
    val device: DeviceFacts,
    val mode: EventMode,
    /** The zone this phone serves as an anchor; null when it is none. */
    val anchorZone: ZoneId?,
    val serviceRunning: Boolean,
    /** Null until read. */
    val service: ServicePrefs?,
    val setup: SetupFacts,
    val bluetooth: BluetoothFacts,
    val wifi: WifiFacts,
    val nfc: NfcFacts,
    val uwb: UwbFacts,
    val power: PowerFacts,
    val alarm: AlarmFacts,
    /** Null unless a team session runs on this phone: a guest phone shows no team state. */
    val team: TeamFacts?,
)

data class DeviceFacts(val maker: String, val model: String, val android: String, val sdk: Int, val appVersion: String)

data class SetupFacts(
    val status: SetupStatus,
    /** Every permission this phone is asked for, optional ones included, with whether it is granted. */
    val permissions: Map<String, Boolean>,
    val vendor: VendorFamily,
    /** The stored flags; null until read. */
    val setupDone: Boolean?,
    val vendorStepConfirmed: Boolean?,
    val uwbPermissionAsked: Boolean?,
    val wifiPermissionAsked: Boolean?,
)

data class BluetoothFacts(
    val radio: RadioState,
    val transmitFailures: Int,
    val fastScan: Boolean,
    val phonesInRange: Int,
    val storedMessages: Int,
    val digest: Int,
)

data class WifiFacts(
    /** Whether this phone can run the Wi-Fi range extender at all. */
    val supported: Boolean,
    /** The range extender setting; null until read or where it is not offered. */
    val setting: Boolean?,
    val runner: String,
    /** Null where the sessions are not known (a test port). */
    val sessions: AwareSessions?,
    val stats: AwareStats,
)

data class NfcFacts(val hardware: Boolean, val on: Boolean, val cardEmulation: Boolean)

data class UwbFacts(val hardware: Boolean, val permission: Boolean, val beingFound: Boolean)

data class PowerFacts(
    val batteryPercent: Int?,
    val charging: Boolean,
    val powerSave: Boolean,
    val deviceIdle: Boolean,
    /** [UsageStatsManager.getAppStandbyBucket]; null before Android 9. */
    val standbyBucket: Int?,
    /** Null before Android 9. */
    val backgroundRestricted: Boolean?,
)

data class AlarmFacts(
    val prefs: AlertPrefs,
    val ringing: RingingState,
    val alarmVolume: Int,
    val alarmVolumeMax: Int,
    val ringerMode: Int,
    val interruptionFilter: Int,
    val notificationsAllowed: Boolean,
    /** The ringing channels that exist, by id, with their importance. */
    val channels: Map<String, Int>,
)

data class TeamFacts(
    /** For each alert muted on this phone, the milliseconds until its mute ends. */
    val mutedFor: List<Long>,
    val silenced: Int,
)

/** What the debug screen shows of [facts]: technical values only, ids shortened, no names or texts (plan D5). */
fun debugSections(facts: DebugFacts): List<DebugSection> = listOf(
    DebugSection(DebugTopic.DEVICE, deviceLines(facts.device)),
    DebugSection(DebugTopic.APP, appLines(facts)),
    DebugSection(DebugTopic.EVENT, eventLines(facts.mode, facts.wallNow)),
    DebugSection(DebugTopic.SETUP, setupLines(facts.setup, facts.device.sdk)),
    DebugSection(DebugTopic.BLUETOOTH, bluetoothLines(facts.bluetooth)),
    DebugSection(DebugTopic.WIFI, wifiLines(facts.wifi)),
    DebugSection(DebugTopic.NFC, nfcLines(facts.nfc)),
    DebugSection(DebugTopic.UWB, uwbLines(facts.uwb)),
    DebugSection(DebugTopic.POWER, powerLines(facts.power)),
    DebugSection(DebugTopic.ALARM, alarmLines(facts.alarm, facts.mode.event, facts.team)),
)

private fun deviceLines(device: DeviceFacts) = listOf(
    DebugLine("phone", "${device.maker} ${device.model}"),
    DebugLine("android", "${device.android} (API ${device.sdk})"),
    DebugLine("app version", device.appVersion),
)

private fun appLines(facts: DebugFacts): List<DebugLine> {
    val role = when (val mode = facts.mode) {
        EventMode.None -> "no event"
        is EventMode.Guest -> if (mode.keptTeam != null) "guest (team code kept)" else "guest"
        is EventMode.Team -> facts.anchorZone?.let { "anchor (zone ${it.value})" } ?: "team"
    }
    val service = facts.service
    return listOfNotNull(
        DebugLine("role", role),
        DebugLine("service", if (facts.serviceRunning) "running" else "stopped"),
        service?.let { DebugLine("switched off", it.switchedOffUntil?.let { until -> "until " + relative(until - facts.wallNow) } ?: "no") },
        service?.let { DebugLine("last service heartbeat", if (it.lastHeartbeatWall == 0L) "never" else relative(it.lastHeartbeatWall - facts.wallNow)) },
        service?.let { DebugLine("service expected to run", yesNo(it.serviceExpected)) },
    )
}

private fun eventLines(mode: EventMode, wallNow: Long): List<DebugLine> {
    val event = mode.event ?: return listOf(DebugLine("event", "none"))
    val common = listOfNotNull(
        DebugLine("event id", Redaction.shortId(event.eventId.value)),
        // A guest code tells neither of the two.
        DebugLine("version", event.version.toString()).takeIf { mode is EventMode.Team },
        DebugLine("created", relative(event.createdAtMillis - wallNow)).takeIf { mode is EventMode.Team },
        DebugLine("ends", relative(event.expiresAtMillis - wallNow)),
        DebugLine("zones", event.zones.size.toString()),
        DebugLine("help point", event.helpPoint?.let { "zone ${it.value}" } ?: "none"),
        DebugLine("guests give", event.identity.name.lowercase().replace('_', ' ')),
        DebugLine("messages to guests", yesNo(event.publicAlerts)),
    )
    if (mode !is EventMode.Team) return common
    return common + teamOptionLines(event)
}

/** The options only team phones act on; a guest phone does not show them. */
private fun teamOptionLines(event: EventInfo) = listOf(
    DebugLine("missing persons", yesNo(event.missingPersons)),
    DebugLine("team chat", yesNo(event.teamChat)),
    DebugLine("reporter picks zone", yesNo(event.reporterPicksZone)),
    DebugLine("silent alarms", yesNo(event.silentAlarms)),
    DebugLine("loud alarms", yesNo(event.loudAlarms)),
    DebugLine("app alarm sound for all", yesNo(event.defaultAlarmSound)),
    DebugLine("heartbeat", "every ${event.heartbeatMinutes} min"),
)

private fun setupLines(setup: SetupFacts, sdk: Int): List<DebugLine> = listOf(
    DebugLine("setup done", yesNo(setup.setupDone)),
    DebugLine("next setup step", nextStep(setup.status, sdk).name.lowercase()),
) + setup.permissions.map { (permission, granted) -> DebugLine(permission.substringAfterLast('.'), yesNo(granted)) } + listOf(
    DebugLine("bluetooth on (setup check)", yesNo(setup.status.bluetoothOn)),
    DebugLine("location on", yesNo(setup.status.locationOn)),
    DebugLine("battery unrestricted", yesNo(setup.status.batteryUnrestricted)),
    DebugLine("phone maker", setup.vendor.name.lowercase()),
    DebugLine("maker's battery step confirmed", yesNo(setup.vendorStepConfirmed)),
    DebugLine("UWB permission asked", yesNo(setup.uwbPermissionAsked)),
    DebugLine("Wi-Fi permission asked", yesNo(setup.wifiPermissionAsked)),
)

private fun bluetoothLines(bt: BluetoothFacts) = listOfNotNull(
    DebugLine("bluetooth on", yesNo(bt.radio.bluetoothOn)),
    DebugLine("advertising and scanning", yesNo(bt.radio.running)),
    DebugLine("can advertise", yesNo(bt.radio.canAdvertise)),
    DebugLine("second advertising set", yesNo(bt.radio.secondAdvertisingSet)),
    DebugLine("fast scan", yesNo(bt.fastScan)),
    bt.radio.lastError?.let { DebugLine("last error", Redaction.scrub(it)) },
    DebugLine("transmit failures", bt.transmitFailures.toString()),
    DebugLine("devices in range", bt.phonesInRange.toString()),
    DebugLine("messages stored", bt.storedMessages.toString()),
    DebugLine("digest", "%08x".format(bt.digest)),
)

/** Without Wi-Fi Aware on this phone only whether it has it and the link's state: the rest stays zero. */
private fun wifiLines(wifi: WifiFacts): List<DebugLine> {
    val basics = listOf(
        DebugLine("Wi-Fi Aware on this phone", yesNo(wifi.supported)),
        DebugLine("range extender setting", if (!wifi.supported) "not offered" else wifi.setting?.let { if (it) "on" else "off" } ?: "unknown"),
        DebugLine("state", wifi.runner),
    )
    return if (wifi.supported) basics + wifiLinkLines(wifi) else basics
}

private fun wifiLinkLines(wifi: WifiFacts) = listOfNotNull(
    wifi.sessions?.let { DebugLine("attached", yesNo(it.attached)) },
    wifi.sessions?.let { DebugLine("publishing", yesNo(it.publishing)) },
    wifi.sessions?.let { DebugLine("subscribing", yesNo(it.subscribing)) },
    DebugLine("link running", yesNo(wifi.stats.running)),
    DebugLine("neighbours", wifi.stats.neighbours.toString()),
    DebugLine("frames sent", wifi.stats.framesSent.toString()),
    DebugLine("frames received", wifi.stats.framesReceived.toString()),
    DebugLine("frames failed", wifi.stats.framesFailed.toString()),
    DebugLine("pulls failed", wifi.stats.pullsFailed.toString()),
    DebugLine("transfers dropped", wifi.stats.transfersDropped.toString()),
)

private fun nfcLines(nfc: NfcFacts) = listOf(
    DebugLine("NFC on this phone", yesNo(nfc.hardware)),
    DebugLine("NFC on", yesNo(nfc.on)),
    DebugLine("can share codes by NFC", yesNo(nfc.cardEmulation)),
)

private fun uwbLines(uwb: UwbFacts) = listOf(
    DebugLine("UWB on this phone", yesNo(uwb.hardware)),
    DebugLine("UWB permission", yesNo(uwb.permission)),
    DebugLine("being found by UWB", yesNo(uwb.beingFound)),
)

private fun powerLines(power: PowerFacts) = listOfNotNull(
    DebugLine("battery", power.batteryPercent?.let { "$it%" } ?: "unknown"),
    DebugLine("charging", yesNo(power.charging)),
    DebugLine("power saver", yesNo(power.powerSave)),
    DebugLine("device idle", yesNo(power.deviceIdle)),
    power.standbyBucket?.let { DebugLine("standby bucket", standbyBucketName(it)) },
    power.backgroundRestricted?.let { DebugLine("background restricted", yesNo(it)) },
)

private fun alarmLines(alarm: AlarmFacts, event: EventInfo?, team: TeamFacts?): List<DebugLine> {
    val applied = alarm.prefs.within(event)
    return listOfNotNull(
        DebugLine("setting", prefsText(alarm.prefs)),
        DebugLine("with the event's rules", prefsText(applied)),
        DebugLine("ringing", alarm.ringing.how.name.lowercase().replace('_', ' ')),
        DebugLine("audio focus", when (alarm.ringing.audioFocus) {
            AudioFocus.GRANTED -> "granted"
            AudioFocus.GRANTED_NOTHING_PLAYED -> "granted, nothing played"
            AudioFocus.REFUSED -> "refused"
            null -> "not asked yet"
        }),
        DebugLine("alarm volume", "${alarm.alarmVolume} of ${alarm.alarmVolumeMax}"),
        DebugLine("ringer mode", ringerModeName(alarm.ringerMode)),
        DebugLine("do not disturb", interruptionFilterName(alarm.interruptionFilter)),
        DebugLine("notifications allowed", yesNo(alarm.notificationsAllowed)),
        DebugLine(
            "ringing channels",
            alarm.channels.entries.sortedBy { it.key }.joinToString { (id, importance) -> "$id ${importanceName(importance)}" }.ifEmpty { "none yet" },
        ),
        team?.let { DebugLine("muted here", if (it.mutedFor.isEmpty()) "none" else "${it.mutedFor.size}, next ends in " + duration(it.mutedFor.min())) },
        team?.let { DebugLine("silenced here", it.silenced.toString()) },
    )
}

private fun prefsText(prefs: AlertPrefs): String {
    val sound = when (prefs.soundUri) {
        null -> "app sound"
        AlertPrefs.PHONE_ALARM -> "phone alarm sound"
        else -> "chosen sound"
    }
    return "${prefs.sound.name.lowercase().replace('_', ' ')} · $sound · ring when silent ${yesNo(prefs.ringWhenSilent)} · always vibrate ${yesNo(prefs.vibratesAlways)}"
}

private fun yesNo(value: Boolean?): String = when (value) {
    true -> "yes"
    false -> "no"
    null -> "unknown"
}

/** [millis] from now in words: "in 2h 05m" or "3m 10s ago". */
internal fun relative(millis: Long): String = if (millis >= 0) "in " + duration(millis) else duration(-millis) + " ago"

internal fun duration(millis: Long): String {
    val seconds = millis / 1_000
    return when {
        seconds >= 3_600 -> "%dh %02dm".format(seconds / 3_600, seconds % 3_600 / 60)
        seconds >= 60 -> "%dm %02ds".format(seconds / 60, seconds % 60)
        else -> "${seconds}s"
    }
}

private fun ringerModeName(mode: Int) = when (mode) {
    AudioManager.RINGER_MODE_SILENT -> "silent"
    AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
    AudioManager.RINGER_MODE_NORMAL -> "normal"
    else -> mode.toString()
}

private fun interruptionFilterName(filter: Int) = when (filter) {
    NotificationManager.INTERRUPTION_FILTER_ALL -> "off"
    NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "priority only"
    NotificationManager.INTERRUPTION_FILTER_ALARMS -> "alarms only"
    NotificationManager.INTERRUPTION_FILTER_NONE -> "total silence"
    else -> "unknown"
}

private fun importanceName(importance: Int) = when (importance) {
    NotificationManager.IMPORTANCE_NONE -> "blocked"
    NotificationManager.IMPORTANCE_MIN -> "min"
    NotificationManager.IMPORTANCE_LOW -> "low"
    NotificationManager.IMPORTANCE_DEFAULT -> "default"
    NotificationManager.IMPORTANCE_HIGH -> "high"
    NotificationManager.IMPORTANCE_MAX -> "max"
    else -> importance.toString()
}

private fun standbyBucketName(bucket: Int) = when (bucket) {
    STANDBY_BUCKET_EXEMPTED -> "exempted"
    UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "active"
    UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "working set"
    UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "frequent"
    UsageStatsManager.STANDBY_BUCKET_RARE -> "rare"
    UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "restricted"
    else -> bucket.toString()
}

/** UsageStatsManager.STANDBY_BUCKET_EXEMPTED, a system API: the bucket of apps exempt from standby. */
private const val STANDBY_BUCKET_EXEMPTED = 5
