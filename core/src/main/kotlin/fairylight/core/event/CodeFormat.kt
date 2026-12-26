package fairylight.core.event

import fairylight.core.EventId
import fairylight.core.ZoneId
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.util.Base64

sealed interface DecodedCode {
    data class Entrance(val code: EntranceCode) : DecodedCode
    data class Team(val code: TeamCode) : DecodedCode
    data class Invalid(val reason: InvalidReason) : DecodedCode
}

enum class InvalidReason { NOT_FAIRYLIGHT, UNSUPPORTED_VERSION, MALFORMED }

/**
 * Text form of the event codes. Entrance codes are web links so a phone camera opens the
 * download page; the app reads the payload after "#". Team codes are never web links.
 * Payload: format version, kind, event fields, then keys; all lengths are u16 prefixes.
 * Version 2 adds the guest identity byte after the zones (version 1 codes mean wrist numbers);
 * version 3 adds a flags byte after it (bit 0: reporters pick the zone; bit 1: the team may
 * send public alerts to guests; bit 2: no team chat, set only when it is off, so codes with the
 * chat stay readable by apps that do not know the bit; bit 3: alarms only vibrate; bit 4: alarms
 * use the app's sound; codes without the byte mean the first two); version 4 adds the heartbeat
 * interval in minutes after the flags. Only team codes with an interval other than the default
 * carry it (guests send no heartbeats), so every other code stays version 3 for older apps.
 * Version 6 adds the help point after the interval: 0 for none, otherwise its zone index plus 1.
 * Version 7 has the layout of version 6; only team codes with missing persons switched off use it
 * (bit 6: no missing persons), so older apps say "update" instead of showing missing persons.
 * Each of these versions holds every field of the versions before it, and a team code is written in
 * the lowest version that carries what it uses, so older apps read as many as possible.
 * Version 8 is for entrance codes only: the layout of version 6 without the creation time, the team
 * code version and the heartbeat interval, which guests have no use for. Every entrance code is
 * written in it; in older ones those fields are read and dropped ([EventInfo.forGuests]).
 * Version 9 has the layout of version 6 too; only team codes whose phones always vibrate use it (bit 7,
 * the last free one of the flags byte).
 */
object CodeFormat {
    const val ENTRANCE_HOST = "fairylight.sunken.dev"
    private const val ENTRANCE_PREFIX = "https://$ENTRANCE_HOST/e#"

    /** Placeholder host of codes made before the app had its own domain; still accepted. */
    private const val LEGACY_ENTRANCE_PREFIX = "https://fairylight.example/e#"
    private const val TEAM_PREFIX = "FLT1:"
    /** Same layout as [FORMAT_VERSION_WITH_HELP_POINT]; only team codes with [FLAG_ALWAYS_VIBRATE] use it, so older apps say "update" instead of "invalid". */
    private const val FORMAT_VERSION_WITH_ALWAYS_VIBRATE: Byte = 9
    private const val FORMAT_VERSION_FOR_GUESTS: Byte = 8
    /** Same layout as [FORMAT_VERSION_WITH_HELP_POINT]; only team codes without missing persons use it, so older apps say "update" instead of "invalid". */
    private const val FORMAT_VERSION_WITHOUT_MISSING_PERSONS: Byte = 7
    private const val FORMAT_VERSION_WITH_HELP_POINT: Byte = 6
    /** Same layout as [FORMAT_VERSION_WITH_HEARTBEAT]; only team codes with loud alarms use it, so older apps say "update" instead of "invalid". */
    private const val FORMAT_VERSION_WITH_LOUD_ALARMS: Byte = 5
    private const val FORMAT_VERSION_WITH_HEARTBEAT: Byte = 4
    private const val FORMAT_VERSION: Byte = 3
    private const val FORMAT_VERSION_WITHOUT_FLAGS: Byte = 2
    private const val FORMAT_VERSION_WITHOUT_IDENTITY: Byte = 1
    private const val FLAG_REPORTER_PICKS_ZONE = 1
    private const val FLAG_PUBLIC_ALERTS = 2
    private const val FLAG_NO_TEAM_CHAT = 4
    private const val FLAG_SILENT_ALARMS = 8
    private const val FLAG_DEFAULT_ALARM_SOUND = 16
    /** Team codes only, in format [FORMAT_VERSION_WITH_LOUD_ALARMS]: guests do not ring and must still join with older apps. */
    private const val FLAG_LOUD_ALARMS = 32
    /** Team codes only, in format [FORMAT_VERSION_WITHOUT_MISSING_PERSONS], set only when missing persons are off: guests never see them. */
    private const val FLAG_NO_MISSING_PERSONS = 64
    /** Team codes only, in format [FORMAT_VERSION_WITH_ALWAYS_VIBRATE]: guests are not alerted. */
    private const val FLAG_ALWAYS_VIBRATE = 128
    private const val FLAGS_BEFORE_THE_BYTE = FLAG_REPORTER_PICKS_ZONE or FLAG_PUBLIC_ALERTS
    private const val KNOWN_FLAGS = FLAG_REPORTER_PICKS_ZONE or FLAG_PUBLIC_ALERTS or FLAG_NO_TEAM_CHAT or FLAG_SILENT_ALARMS or FLAG_DEFAULT_ALARM_SOUND or FLAG_LOUD_ALARMS or
        FLAG_NO_MISSING_PERSONS or FLAG_ALWAYS_VIBRATE
    private const val KIND_ENTRANCE: Byte = 1
    private const val KIND_TEAM: Byte = 2
    private const val MAX_KEY_BYTES = 4_096
    private const val NO_HELP_POINT: Byte = 0

    /** The end of the year 9999: no real event ends later, and time arithmetic stays far from overflow. */
    private const val LATEST_EXPIRY = 253_402_300_799_999

    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun encodeEntrance(code: EntranceCode): String =
        ENTRANCE_PREFIX + encoder.encodeToString(write(KIND_ENTRANCE, code.event, code.verifyKey, code.wristKey))

    fun encodeTeam(code: TeamCode): String =
        TEAM_PREFIX + encoder.encodeToString(write(KIND_TEAM, code.event, code.teamKey, code.signingKey, code.wristPrivateKey))

    private val codeInText = Regex(
        "(?:" + listOf(ENTRANCE_PREFIX, LEGACY_ENTRANCE_PREFIX, TEAM_PREFIX).joinToString("|") { Regex.escape(it) } + ")[A-Za-z0-9_-]+",
    )

    /** The first Fairylight code inside shared text (e.g. a chat message with the link), or null. */
    fun find(text: String): String? = codeInText.find(text)?.value

    fun decode(text: String): DecodedCode {
        val (expectedKind, encoded) = when {
            text.startsWith(ENTRANCE_PREFIX) -> KIND_ENTRANCE to text.removePrefix(ENTRANCE_PREFIX)
            text.startsWith(LEGACY_ENTRANCE_PREFIX) -> KIND_ENTRANCE to text.removePrefix(LEGACY_ENTRANCE_PREFIX)
            text.startsWith(TEAM_PREFIX) -> KIND_TEAM to text.removePrefix(TEAM_PREFIX)
            else -> return DecodedCode.Invalid(InvalidReason.NOT_FAIRYLIGHT)
        }
        val bytes = try {
            Base64.getUrlDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            return DecodedCode.Invalid(InvalidReason.MALFORMED)
        }
        return try {
            read(ByteBuffer.wrap(bytes), expectedKind)
        } catch (_: BufferUnderflowException) {
            DecodedCode.Invalid(InvalidReason.MALFORMED)
        } catch (_: IllegalArgumentException) {
            DecodedCode.Invalid(InvalidReason.MALFORMED)
        }
    }

    private fun write(kind: Byte, event: EventInfo, vararg keys: ByteArray): ByteArray {
        val forGuests = kind == KIND_ENTRANCE
        validate(event)
        if (forGuests) validateExpiry(event) else validateTimes(event)
        val name = event.name.encodeToByteArray()
        val zones = event.zones.map { it.encodeToByteArray() }
        val format = formatFor(kind, event)
        val withHeartbeat = !forGuests && format >= FORMAT_VERSION_WITH_HEARTBEAT
        val withHelpPoint = format >= FORMAT_VERSION_WITH_HELP_POINT
        val size = 2 + 4 + 2 + name.size + 8 + (if (forGuests) 0 else 8 + 4) + 1 + zones.sumOf { 2 + it.size } + 2 +
            (if (withHeartbeat) 1 else 0) + (if (withHelpPoint) 1 else 0) + keys.sumOf { 2 + it.size }
        val buffer = ByteBuffer.allocate(size)
            .put(format).put(kind)
            .putInt(event.eventId.value)
        buffer.putBlob(name)
        if (!forGuests) buffer.putLong(event.createdAtMillis)
        buffer.putLong(event.expiresAtMillis)
        if (!forGuests) buffer.putInt(event.version)
        buffer.put(zones.size.toByte())
        zones.forEach { buffer.putBlob(it) }
        buffer.put(event.identity.wire)
        buffer.put(
            ((if (event.reporterPicksZone) FLAG_REPORTER_PICKS_ZONE else 0) or
                (if (event.publicAlerts) FLAG_PUBLIC_ALERTS else 0) or
                (if (event.teamChat) 0 else FLAG_NO_TEAM_CHAT) or
                (if (event.silentAlarms) FLAG_SILENT_ALARMS else 0) or
                (if (event.defaultAlarmSound) FLAG_DEFAULT_ALARM_SOUND else 0) or
                (if (event.loudAlarms && !forGuests) FLAG_LOUD_ALARMS else 0) or
                (if (!event.missingPersons && !forGuests) FLAG_NO_MISSING_PERSONS else 0) or
                (if (event.alwaysVibrate && !forGuests) FLAG_ALWAYS_VIBRATE else 0)).toByte(),
        )
        if (withHeartbeat) buffer.put(event.heartbeatMinutes.toByte())
        if (withHelpPoint) buffer.put(event.helpPoint?.let { it.value + 1 }?.toByte() ?: NO_HELP_POINT)
        keys.forEach {
            require(it.size in 1..MAX_KEY_BYTES) { "Key size out of range" }
            buffer.putBlob(it)
        }
        return buffer.array()
    }

    /** The lowest format that carries everything [event] uses in a code of [kind]. */
    private fun formatFor(kind: Byte, event: EventInfo): Byte = when {
        kind == KIND_ENTRANCE -> FORMAT_VERSION_FOR_GUESTS
        event.alwaysVibrate -> FORMAT_VERSION_WITH_ALWAYS_VIBRATE
        !event.missingPersons -> FORMAT_VERSION_WITHOUT_MISSING_PERSONS
        event.helpPoint != null -> FORMAT_VERSION_WITH_HELP_POINT
        event.loudAlarms -> FORMAT_VERSION_WITH_LOUD_ALARMS
        event.heartbeatMinutes != EventInfo.DEFAULT_HEARTBEAT_MINUTES -> FORMAT_VERSION_WITH_HEARTBEAT
        else -> FORMAT_VERSION
    }

    private fun read(buffer: ByteBuffer, expectedKind: Byte): DecodedCode {
        val format = buffer.get()
        if (format !in FORMAT_VERSION_WITHOUT_IDENTITY..FORMAT_VERSION_WITH_ALWAYS_VIBRATE) return DecodedCode.Invalid(InvalidReason.UNSUPPORTED_VERSION)
        require(buffer.get() == expectedKind) { "Kind does not match prefix" }
        val forGuests = format == FORMAT_VERSION_FOR_GUESTS
        require(!forGuests || expectedKind == KIND_ENTRANCE) { "Guest format in a team code" }
        val eventId = EventId(buffer.getInt())
        val name = buffer.getBlob().decodeToString()
        val createdAt = if (forGuests) 0 else buffer.getLong()
        val expiresAt = buffer.getLong()
        val version = if (forGuests) 1 else buffer.getInt()
        val zoneCount = buffer.get().toInt() and 0xFF
        require(zoneCount <= EventInfo.MAX_ZONES) { "Too many zones" }
        val zones = List(zoneCount) { buffer.getBlob().decodeToString() }
        val identity = if (format == FORMAT_VERSION_WITHOUT_IDENTITY) {
            GuestIdentity.WRIST_NUMBER
        } else {
            requireNotNull(GuestIdentity.fromWire(buffer.get())) { "Unknown guest identity" }
        }
        // Codes from before the flags byte meant: reporters pick the zone, public alerts allowed.
        val flags = if (format <= FORMAT_VERSION_WITHOUT_FLAGS) FLAGS_BEFORE_THE_BYTE else buffer.get().toInt() and 0xFF
        val known = if (format == FORMAT_VERSION_WITH_ALWAYS_VIBRATE) KNOWN_FLAGS else KNOWN_FLAGS and FLAG_ALWAYS_VIBRATE.inv()
        require(flags and known.inv() == 0) { "Unknown event flags" }
        val heartbeat = if (!forGuests && format >= FORMAT_VERSION_WITH_HEARTBEAT) buffer.get().toInt() and 0xFF else EventInfo.DEFAULT_HEARTBEAT_MINUTES
        val helpPoint = if (format >= FORMAT_VERSION_WITH_HELP_POINT) (buffer.get().toInt() and 0xFF).takeIf { it != 0 }?.let { ZoneId(it - 1) } else null
        val event = EventInfo(
            eventId, name, createdAt, expiresAt, version, zones, identity,
            reporterPicksZone = flags and FLAG_REPORTER_PICKS_ZONE != 0,
            publicAlerts = flags and FLAG_PUBLIC_ALERTS != 0,
            teamChat = flags and FLAG_NO_TEAM_CHAT == 0,
            silentAlarms = flags and FLAG_SILENT_ALARMS != 0,
            defaultAlarmSound = flags and FLAG_DEFAULT_ALARM_SOUND != 0,
            loudAlarms = flags and FLAG_LOUD_ALARMS != 0,
            alwaysVibrate = flags and FLAG_ALWAYS_VIBRATE != 0,
            missingPersons = flags and FLAG_NO_MISSING_PERSONS == 0,
            heartbeatMinutes = heartbeat,
            helpPoint = helpPoint,
        )
        validate(event)
        if (forGuests) validateExpiry(event) else validateTimes(event)
        val decoded = if (expectedKind == KIND_ENTRANCE) {
            DecodedCode.Entrance(EntranceCode(event.forGuests(), buffer.getKey(), buffer.getKey()))
        } else {
            DecodedCode.Team(TeamCode(event, buffer.getKey(), buffer.getKey(), buffer.getKey()))
        }
        require(!buffer.hasRemaining()) { "Trailing bytes" }
        return decoded
    }

    private fun validate(event: EventInfo) {
        require(event.name.isNotBlank() && event.name.length <= EventInfo.MAX_NAME_LENGTH) { "Bad name" }
        require(event.zones.size <= EventInfo.MAX_ZONES) { "Too many zones" }
        require(event.zones.all { it.isNotBlank() && it.length <= EventInfo.MAX_ZONE_LENGTH }) { "Bad zone" }
        require(event.version >= 1) { "Bad version" }
        require(event.heartbeatMinutes in EventInfo.HEARTBEAT_MINUTES) { "Heartbeat interval out of range" }
        require(event.helpPoint == null || event.helpPoint.value in event.zones.indices) { "Help point is not a zone" }
    }

    private fun validateTimes(event: EventInfo) {
        require(event.createdAtMillis >= 0) { "Creation before 1970" }
        require(event.expiresAtMillis > event.createdAtMillis) { "Expiry before creation" }
        require(event.expiresAtMillis - event.createdAtMillis <= EventInfo.MAX_SPAN_MILLIS) { "Event too long" }
    }

    /** A guest code does not say when its event was made, so only an impossible expiry is refused. */
    private fun validateExpiry(event: EventInfo) {
        require(event.expiresAtMillis in 1..LATEST_EXPIRY) { "Impossible expiry" }
    }

    private fun ByteBuffer.putBlob(bytes: ByteArray) {
        require(bytes.size <= 0xFFFF) { "Field too long" }
        putShort(bytes.size.toShort())
        put(bytes)
    }

    private fun ByteBuffer.getBlob(): ByteArray {
        val length = getShort().toInt() and 0xFFFF
        if (length > remaining()) throw BufferUnderflowException()
        return ByteArray(length).also { get(it) }
    }

    private fun ByteBuffer.getKey(): ByteArray = getBlob().also { require(it.size in 1..MAX_KEY_BYTES) { "Key size out of range" } }
}
