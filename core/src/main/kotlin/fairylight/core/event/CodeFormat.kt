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
 * Each version holds every field of the versions before it, and a code is written in the lowest
 * version that carries what it uses, so codes without a help point stay readable by older apps.
 */
object CodeFormat {
    const val ENTRANCE_HOST = "fairylight.sunken.dev"
    private const val ENTRANCE_PREFIX = "https://$ENTRANCE_HOST/e#"

    /** Placeholder host of codes made before the app had its own domain; still accepted. */
    private const val LEGACY_ENTRANCE_PREFIX = "https://fairylight.example/e#"
    private const val TEAM_PREFIX = "FLT1:"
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
    private const val FLAGS_BEFORE_THE_BYTE = FLAG_REPORTER_PICKS_ZONE or FLAG_PUBLIC_ALERTS
    private const val KNOWN_FLAGS = FLAG_REPORTER_PICKS_ZONE or FLAG_PUBLIC_ALERTS or FLAG_NO_TEAM_CHAT or FLAG_SILENT_ALARMS or FLAG_DEFAULT_ALARM_SOUND or FLAG_LOUD_ALARMS or
        FLAG_NO_MISSING_PERSONS
    private const val KIND_ENTRANCE: Byte = 1
    private const val KIND_TEAM: Byte = 2
    private const val MAX_KEY_BYTES = 4_096
    private const val NO_HELP_POINT: Byte = 0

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
        validate(event)
        val name = event.name.encodeToByteArray()
        val zones = event.zones.map { it.encodeToByteArray() }
        val format = formatFor(kind, event)
        val withHeartbeat = format >= FORMAT_VERSION_WITH_HEARTBEAT
        val withHelpPoint = format >= FORMAT_VERSION_WITH_HELP_POINT
        val size = 2 + 4 + 2 + name.size + 8 + 8 + 4 + 1 + zones.sumOf { 2 + it.size } + 2 +
            (if (withHeartbeat) 1 else 0) + (if (withHelpPoint) 1 else 0) + keys.sumOf { 2 + it.size }
        val buffer = ByteBuffer.allocate(size)
            .put(format).put(kind)
            .putInt(event.eventId.value)
        buffer.putBlob(name)
        buffer.putLong(event.createdAtMillis).putLong(event.expiresAtMillis).putInt(event.version)
        buffer.put(zones.size.toByte())
        zones.forEach { buffer.putBlob(it) }
        buffer.put(event.identity.wire)
        buffer.put(
            ((if (event.reporterPicksZone) FLAG_REPORTER_PICKS_ZONE else 0) or
                (if (event.publicAlerts) FLAG_PUBLIC_ALERTS else 0) or
                (if (event.teamChat) 0 else FLAG_NO_TEAM_CHAT) or
                (if (event.silentAlarms) FLAG_SILENT_ALARMS else 0) or
                (if (event.defaultAlarmSound) FLAG_DEFAULT_ALARM_SOUND else 0) or
                (if (event.loudAlarms && kind == KIND_TEAM) FLAG_LOUD_ALARMS else 0) or
                (if (!event.missingPersons && kind == KIND_TEAM) FLAG_NO_MISSING_PERSONS else 0)).toByte(),
        )
        if (withHeartbeat) buffer.put((if (kind == KIND_TEAM) event.heartbeatMinutes else EventInfo.DEFAULT_HEARTBEAT_MINUTES).toByte())
        if (withHelpPoint) buffer.put(event.helpPoint?.let { it.value + 1 }?.toByte() ?: NO_HELP_POINT)
        keys.forEach {
            require(it.size in 1..MAX_KEY_BYTES) { "Key size out of range" }
            buffer.putBlob(it)
        }
        return buffer.array()
    }

    /** The lowest format that carries everything [event] uses in a code of [kind]. */
    private fun formatFor(kind: Byte, event: EventInfo): Byte = when {
        kind == KIND_TEAM && !event.missingPersons -> FORMAT_VERSION_WITHOUT_MISSING_PERSONS
        event.helpPoint != null -> FORMAT_VERSION_WITH_HELP_POINT
        kind == KIND_TEAM && event.loudAlarms -> FORMAT_VERSION_WITH_LOUD_ALARMS
        kind == KIND_TEAM && event.heartbeatMinutes != EventInfo.DEFAULT_HEARTBEAT_MINUTES -> FORMAT_VERSION_WITH_HEARTBEAT
        else -> FORMAT_VERSION
    }

    private fun read(buffer: ByteBuffer, expectedKind: Byte): DecodedCode {
        val format = buffer.get()
        if (format !in FORMAT_VERSION_WITHOUT_IDENTITY..FORMAT_VERSION_WITHOUT_MISSING_PERSONS) return DecodedCode.Invalid(InvalidReason.UNSUPPORTED_VERSION)
        require(buffer.get() == expectedKind) { "Kind does not match prefix" }
        val eventId = EventId(buffer.getInt())
        val name = buffer.getBlob().decodeToString()
        val createdAt = buffer.getLong()
        val expiresAt = buffer.getLong()
        val version = buffer.getInt()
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
        require(flags and KNOWN_FLAGS.inv() == 0) { "Unknown event flags" }
        val heartbeat = if (format >= FORMAT_VERSION_WITH_HEARTBEAT) buffer.get().toInt() and 0xFF else EventInfo.DEFAULT_HEARTBEAT_MINUTES
        val helpPoint = if (format >= FORMAT_VERSION_WITH_HELP_POINT) (buffer.get().toInt() and 0xFF).takeIf { it != 0 }?.let { ZoneId(it - 1) } else null
        val event = EventInfo(
            eventId, name, createdAt, expiresAt, version, zones, identity,
            reporterPicksZone = flags and FLAG_REPORTER_PICKS_ZONE != 0,
            publicAlerts = flags and FLAG_PUBLIC_ALERTS != 0,
            teamChat = flags and FLAG_NO_TEAM_CHAT == 0,
            silentAlarms = flags and FLAG_SILENT_ALARMS != 0,
            defaultAlarmSound = flags and FLAG_DEFAULT_ALARM_SOUND != 0,
            loudAlarms = flags and FLAG_LOUD_ALARMS != 0,
            missingPersons = flags and FLAG_NO_MISSING_PERSONS == 0,
            heartbeatMinutes = heartbeat,
            helpPoint = helpPoint,
        ).also(::validate)
        val decoded = if (expectedKind == KIND_ENTRANCE) {
            DecodedCode.Entrance(EntranceCode(event, buffer.getKey(), buffer.getKey()))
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
        require(event.createdAtMillis >= 0) { "Creation before 1970" }
        require(event.expiresAtMillis > event.createdAtMillis) { "Expiry before creation" }
        require(event.expiresAtMillis - event.createdAtMillis <= EventInfo.MAX_SPAN_MILLIS) { "Event too long" }
        require(event.version >= 1) { "Bad version" }
        require(event.heartbeatMinutes in EventInfo.HEARTBEAT_MINUTES) { "Heartbeat interval out of range" }
        require(event.helpPoint == null || event.helpPoint.value in event.zones.indices) { "Help point is not a zone" }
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
