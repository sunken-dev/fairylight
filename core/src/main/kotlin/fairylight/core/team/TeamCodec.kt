package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Plaintext form of a [TeamMessage]: kind | atWall(8) | fields. Short texts are u8-length
 * UTF-8, long ones (broadcast, note) u16. Decrypted bytes still come from other phones, so
 * [decode] returns null for anything malformed and never throws.
 */
object TeamCodec {
    /** Keeps a sealed message well inside one envelope (EnvelopeCodec.MAX_BYTES). */
    const val MAX_PLAIN_BYTES = 760
    private const val KIND_SIGHTING: Byte = 1
    private const val KIND_RESOLVED: Byte = 2
    private const val KIND_BROADCAST: Byte = 3
    private const val KIND_STATUS: Byte = 4
    private const val KIND_MISSING: Byte = 5
    private const val KIND_FOUND: Byte = 6
    private const val KIND_ALERT_ZONE: Byte = 7
    private const val KIND_TEAM_CALL: Byte = 8
    private const val KIND_COMING: Byte = 9
    private const val KIND_NEIGHBORS: Byte = 10
    private const val KIND_BEACON_ZONE: Byte = 11

    /** A chat message answering another: a kind of its own, so a cut-off reply never reads as a plain message. */
    private const val KIND_REPLY: Byte = 12
    private const val KIND_BROADCAST_EDIT: Byte = 13
    private const val KIND_BROADCAST_DELETE: Byte = 14
    private const val KIND_BROADCAST_REACTION: Byte = 15
    private const val KIND_BROADCAST_PIN: Byte = 16
    private const val UNPINNED: Byte = 0
    private const val PINNED: Byte = 1
    private const val NO_ZONE = 0xFF
    private const val NO_WHO: Byte = 0
    private const val HAS_WHO: Byte = 1

    fun encodeOrNull(message: TeamMessage): ByteArray? = try {
        encode(message)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun encode(message: TeamMessage): ByteArray {
        val buffer = ByteBuffer.allocate(2_048)
        when (message) {
            is TeamMessage.Sighting -> {
                buffer.put(KIND_SIGHTING).putLong(message.atWall).putLong(message.id.value).putZone(message.zone)
                if (message.who == null) buffer.put(NO_WHO) else buffer.put(HAS_WHO).putWho(message.who)
                buffer.putName(message.reporter)
                require(message.note == null || (message.note.isNotBlank() && message.note.length <= TeamMessage.MAX_SIGHTING_NOTE_LENGTH)) { "Bad note" }
                buffer.putText(message.note.orEmpty())
            }
            is TeamMessage.AlertResolved -> buffer.put(KIND_RESOLVED).putLong(message.atWall).putLong(message.alertId.value).putName(message.by)
            is TeamMessage.Broadcast -> {
                if (message.replyTo == null) {
                    buffer.put(KIND_BROADCAST).putLong(message.atWall).putLong(message.id.value)
                } else {
                    buffer.put(KIND_REPLY).putLong(message.atWall).putLong(message.id.value).putLong(message.replyTo.value)
                }
                buffer.putLongText(message.text, TeamMessage.MAX_BROADCAST_LENGTH).putName(message.from).putLong(message.member)
            }
            is TeamMessage.Status -> buffer.put(KIND_STATUS).putLong(message.atWall).putLong(message.member)
                .put(statusByte(message)).putName(message.name).putPronouns(message.pronouns)
            is TeamMessage.Missing -> buffer.put(KIND_MISSING).putLong(message.atWall).putLong(message.id.value)
                .putWho(message.who).putLongText(message.note, TeamMessage.MAX_NOTE_LENGTH, allowEmpty = true).putName(message.by)
            is TeamMessage.Found -> buffer.put(KIND_FOUND).putLong(message.atWall).putLong(message.missingId.value).putName(message.by)
            is TeamMessage.AlertZone -> buffer.put(KIND_ALERT_ZONE).putLong(message.atWall).putLong(message.alertId.value).putZone(message.zone)
            is TeamMessage.TeamCall -> buffer.put(KIND_TEAM_CALL).putLong(message.atWall).putLong(message.id.value).putLong(message.member)
                .putZone(message.zone).putName(message.from)
            is TeamMessage.Coming -> buffer.put(KIND_COMING).putLong(message.atWall).putLong(message.callId.value).putName(message.by)
            is TeamMessage.Neighbors -> {
                require(message.heard.size <= TeamMessage.MAX_HEARD) { "Too many neighbours" }
                buffer.put(KIND_NEIGHBORS).putLong(message.atWall).putLong(message.member).putInt(message.peer).put(message.role.wire)
                if (message.zone == null) buffer.put(NO_ZONE.toByte()) else buffer.putZone(message.zone)
                if (message.name == null) buffer.put(NO_WHO) else buffer.put(HAS_WHO).putName(message.name)
                buffer.putShort(message.othersInRange.coerceIn(0, 0xFFFF).toShort()).put(message.heard.size.toByte())
                message.heard.forEach { buffer.putInt(it.peer).put(it.rssi.coerceIn(-128, 127).toByte()) }
                require(message.battery == null || message.battery in 0..100) { "Battery out of range" }
                buffer.put((message.battery ?: UNKNOWN_BATTERY).toByte()).put(if (message.charging) 1 else 0)
            }
            is TeamMessage.BroadcastEdit -> buffer.put(KIND_BROADCAST_EDIT).putLong(message.atWall).putLong(message.broadcastId.value).putLong(message.member)
                .putLongText(message.text, TeamMessage.MAX_BROADCAST_LENGTH)
            is TeamMessage.BroadcastDelete -> buffer.put(KIND_BROADCAST_DELETE).putLong(message.atWall).putLong(message.broadcastId.value).putLong(message.member)
            is TeamMessage.BroadcastReaction -> buffer.put(KIND_BROADCAST_REACTION).putLong(message.atWall).putLong(message.broadcastId.value).putLong(message.member)
                .putName(message.name).putReaction(message.emoji)
            is TeamMessage.BroadcastPin -> buffer.put(KIND_BROADCAST_PIN).putLong(message.atWall).putLong(message.broadcastId.value).putLong(message.member)
                .putName(message.name).put(if (message.pinned) PINNED else UNPINNED)
            is TeamMessage.BeaconZone -> buffer.put(KIND_BEACON_ZONE).putLong(message.atWall).putLong(message.beaconId).putZone(message.zone).putName(message.by)
        }
        require(buffer.position() <= MAX_PLAIN_BYTES) { "Message too large" }
        return buffer.array().copyOf(buffer.position())
    }

    fun decode(bytes: ByteArray): TeamMessage? {
        val buffer = ByteBuffer.wrap(bytes)
        return try {
            val kind = buffer.get()
            val at = buffer.getLong()
            val message = when (kind) {
                KIND_SIGHTING -> {
                    val id = MessageId(buffer.getLong())
                    val zone = ZoneId(buffer.get().toInt() and 0xFF)
                    val who = when (buffer.get()) {
                        NO_WHO -> null
                        HAS_WHO -> buffer.getWho() ?: return null
                        else -> return null
                    }
                    val reporter = buffer.getName() ?: return null
                    val note = buffer.getText()
                    if (note.length > TeamMessage.MAX_SIGHTING_NOTE_LENGTH || (note.isNotEmpty() && note.isBlank())) return null
                    TeamMessage.Sighting(id, at, who, zone, reporter, note.ifEmpty { null })
                }
                KIND_RESOLVED -> TeamMessage.AlertResolved(MessageId(buffer.getLong()), at, buffer.getName() ?: return null)
                KIND_BROADCAST, KIND_REPLY -> {
                    val id = MessageId(buffer.getLong())
                    val replyTo = if (kind == KIND_REPLY) MessageId(buffer.getLong()) else null
                    val text = buffer.getLongText(TeamMessage.MAX_BROADCAST_LENGTH) ?: return null
                    val from = buffer.getName() ?: return null
                    TeamMessage.Broadcast(id, at, text, from, member = buffer.getLong(), replyTo = replyTo)
                }
                KIND_BROADCAST_EDIT -> {
                    val id = MessageId(buffer.getLong())
                    val member = buffer.getLong()
                    TeamMessage.BroadcastEdit(id, at, buffer.getLongText(TeamMessage.MAX_BROADCAST_LENGTH) ?: return null, member)
                }
                KIND_BROADCAST_DELETE -> TeamMessage.BroadcastDelete(MessageId(buffer.getLong()), at, member = buffer.getLong())
                KIND_BROADCAST_REACTION -> {
                    val id = MessageId(buffer.getLong())
                    val member = buffer.getLong()
                    val name = buffer.getName() ?: return null
                    val emoji = buffer.getText()
                    if (emoji.isNotEmpty() && !validReaction(emoji)) return null
                    TeamMessage.BroadcastReaction(id, at, member, name, emoji.ifEmpty { null })
                }
                KIND_BROADCAST_PIN -> {
                    val id = MessageId(buffer.getLong())
                    val member = buffer.getLong()
                    val name = buffer.getName() ?: return null
                    val pinned = when (buffer.get()) {
                        PINNED -> true
                        UNPINNED -> false
                        else -> return null
                    }
                    TeamMessage.BroadcastPin(id, at, member, name, pinned)
                }
                KIND_STATUS -> {
                    val member = buffer.getLong()
                    val state = buffer.get()
                    if (state !in STATUS_FREE..STATUS_OFF_DUTY) return null
                    val busy = state == STATUS_BUSY
                    val name = buffer.getName() ?: return null
                    val pronouns = buffer.getText()
                    if (pronouns.length > TeamMessage.MAX_PRONOUNS_LENGTH || (pronouns.isNotEmpty() && pronouns.isBlank())) return null
                    TeamMessage.Status(member, at, name, busy, pronouns.ifEmpty { null }, left = state == STATUS_LEFT, offDuty = state == STATUS_OFF_DUTY)
                }
                KIND_MISSING -> {
                    val id = MessageId(buffer.getLong())
                    val who = buffer.getWho() ?: return null
                    val note = buffer.getLongText(TeamMessage.MAX_NOTE_LENGTH, allowEmpty = true) ?: return null
                    TeamMessage.Missing(id, at, who, note, buffer.getName() ?: return null)
                }
                KIND_FOUND -> TeamMessage.Found(MessageId(buffer.getLong()), at, buffer.getName() ?: return null)
                KIND_ALERT_ZONE -> TeamMessage.AlertZone(MessageId(buffer.getLong()), at, ZoneId(buffer.get().toInt() and 0xFF))
                KIND_TEAM_CALL -> {
                    val id = MessageId(buffer.getLong())
                    val member = buffer.getLong()
                    val zone = ZoneId(buffer.get().toInt() and 0xFF)
                    TeamMessage.TeamCall(id, at, buffer.getName() ?: return null, zone, member)
                }
                KIND_COMING -> TeamMessage.Coming(MessageId(buffer.getLong()), at, buffer.getName() ?: return null)
                KIND_NEIGHBORS -> {
                    val member = buffer.getLong()
                    val peer = buffer.getInt()
                    val roleWire = buffer.get()
                    val role = TeamMessage.DeviceRole.entries.firstOrNull { it.wire == roleWire } ?: return null
                    val zone = (buffer.get().toInt() and 0xFF).takeIf { it != NO_ZONE }?.let(::ZoneId)
                    val name = when (buffer.get()) {
                        NO_WHO -> null
                        HAS_WHO -> buffer.getName() ?: return null
                        else -> return null
                    }
                    val others = buffer.getShort().toInt() and 0xFFFF
                    val count = buffer.get().toInt() and 0xFF
                    if (count > TeamMessage.MAX_HEARD) return null
                    val heard = List(count) { TeamMessage.Heard(buffer.getInt(), buffer.get().toInt()) }
                    // Older builds end here; newer ones add the battery and whether it charges.
                    var battery: Int? = null
                    var charging = false
                    if (buffer.hasRemaining()) {
                        val level = buffer.get().toInt() and 0xFF
                        val charge = buffer.get().toInt()
                        if ((level > 100 && level != UNKNOWN_BATTERY) || charge !in 0..1) return null
                        battery = level.takeIf { it != UNKNOWN_BATTERY }
                        charging = charge == 1
                    }
                    TeamMessage.Neighbors(member, at, peer, role, zone, name, others, heard, battery, charging)
                }
                KIND_BEACON_ZONE -> {
                    val beacon = buffer.getLong()
                    val zone = ZoneId(buffer.get().toInt() and 0xFF)
                    TeamMessage.BeaconZone(beacon, at, zone, buffer.getName() ?: return null)
                }
                else -> return null
            }
            if (buffer.hasRemaining()) null else message
        } catch (_: BufferUnderflowException) {
            null
        }
    }

    private fun ByteBuffer.putZone(zone: ZoneId): ByteBuffer {
        require(zone.value in 0..255) { "Zone out of range" }
        return put(zone.value.toByte())
    }

    private fun ByteBuffer.putWho(who: String): ByteBuffer {
        require(who.isNotBlank() && who.length <= TeamMessage.MAX_WHO_LENGTH) { "Bad who" }
        return putText(who)
    }

    private fun ByteBuffer.getWho(): String? = getText().takeIf { it.isNotBlank() && it.length <= TeamMessage.MAX_WHO_LENGTH }

    private fun ByteBuffer.putName(name: String): ByteBuffer {
        require(name.isNotBlank() && name.length <= TeamMessage.MAX_NAME_LENGTH) { "Bad name" }
        return putText(name)
    }

    private fun ByteBuffer.getName(): String? = getText().takeIf { it.isNotBlank() && it.length <= TeamMessage.MAX_NAME_LENGTH }

    private fun validReaction(emoji: String): Boolean = emoji.isNotBlank() && emoji.length <= TeamMessage.MAX_REACTION_LENGTH

    /** Empty means taken back. */
    private fun ByteBuffer.putReaction(emoji: String?): ByteBuffer {
        require(emoji == null || validReaction(emoji)) { "Bad reaction" }
        return putText(emoji.orEmpty())
    }

    /** Empty means none. */
    private fun ByteBuffer.putPronouns(pronouns: String?): ByteBuffer {
        require(pronouns == null || (pronouns.isNotBlank() && pronouns.length <= TeamMessage.MAX_PRONOUNS_LENGTH)) { "Bad pronouns" }
        return putText(pronouns.orEmpty())
    }

    private fun ByteBuffer.putText(text: String): ByteBuffer {
        val bytes = text.encodeToByteArray()
        require(bytes.size <= 255) { "Text too long" }
        return put(bytes.size.toByte()).put(bytes)
    }

    private fun ByteBuffer.getText(): String {
        val length = get().toInt() and 0xFF
        if (length > remaining()) throw BufferUnderflowException()
        return ByteArray(length).also { get(it) }.decodeToString()
    }

    private fun ByteBuffer.putLongText(text: String, max: Int, allowEmpty: Boolean = false): ByteBuffer {
        require((allowEmpty || text.isNotBlank()) && text.length <= max) { "Bad text" }
        val bytes = text.encodeToByteArray()
        return putShort(bytes.size.toShort()).put(bytes)
    }

    private fun ByteBuffer.getLongText(max: Int, allowEmpty: Boolean = false): String? {
        val length = getShort().toInt() and 0xFFFF
        if (length > remaining()) throw BufferUnderflowException()
        val text = ByteArray(length).also { get(it) }.decodeToString()
        return text.takeIf { (allowEmpty || it.isNotBlank()) && it.length <= max }
    }
}

private const val UNKNOWN_BATTERY = 0xFF

private const val STATUS_FREE: Byte = 0
private const val STATUS_BUSY: Byte = 1

/** The member left the event; sent once on leaving. */
private const val STATUS_LEFT: Byte = 2

/** The member switched to guest mode; older builds drop this status. */
private const val STATUS_OFF_DUTY: Byte = 3

private fun statusByte(status: TeamMessage.Status): Byte = when {
    status.left -> STATUS_LEFT
    status.offDuty -> STATUS_OFF_DUTY
    status.busy -> STATUS_BUSY
    else -> STATUS_FREE
}
