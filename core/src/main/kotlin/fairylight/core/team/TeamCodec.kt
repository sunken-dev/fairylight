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
            }
            is TeamMessage.AlertResolved -> buffer.put(KIND_RESOLVED).putLong(message.atWall).putLong(message.alertId.value).putName(message.by)
            is TeamMessage.Broadcast -> buffer.put(KIND_BROADCAST).putLong(message.atWall).putLong(message.id.value)
                .putLongText(message.text, TeamMessage.MAX_BROADCAST_LENGTH).putName(message.from)
            is TeamMessage.Status -> buffer.put(KIND_STATUS).putLong(message.atWall).putLong(message.member)
                .put(if (message.busy) 1 else 0).putName(message.name).putPronouns(message.pronouns)
            is TeamMessage.Missing -> buffer.put(KIND_MISSING).putLong(message.atWall).putLong(message.id.value)
                .putWho(message.who).putLongText(message.note, TeamMessage.MAX_NOTE_LENGTH).putName(message.by)
            is TeamMessage.Found -> buffer.put(KIND_FOUND).putLong(message.atWall).putLong(message.missingId.value).putName(message.by)
            is TeamMessage.AlertZone -> buffer.put(KIND_ALERT_ZONE).putLong(message.atWall).putLong(message.alertId.value).putZone(message.zone)
            is TeamMessage.TeamCall -> buffer.put(KIND_TEAM_CALL).putLong(message.atWall).putLong(message.id.value).putLong(message.member)
                .putZone(message.zone).putName(message.from)
            is TeamMessage.Coming -> buffer.put(KIND_COMING).putLong(message.atWall).putLong(message.callId.value).putName(message.by)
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
                    TeamMessage.Sighting(id, at, who, zone, buffer.getName() ?: return null)
                }
                KIND_RESOLVED -> TeamMessage.AlertResolved(MessageId(buffer.getLong()), at, buffer.getName() ?: return null)
                KIND_BROADCAST -> {
                    val id = MessageId(buffer.getLong())
                    val text = buffer.getLongText(TeamMessage.MAX_BROADCAST_LENGTH) ?: return null
                    TeamMessage.Broadcast(id, at, text, buffer.getName() ?: return null)
                }
                KIND_STATUS -> {
                    val member = buffer.getLong()
                    val busy = when (buffer.get()) {
                        0.toByte() -> false
                        1.toByte() -> true
                        else -> return null
                    }
                    val name = buffer.getName() ?: return null
                    val pronouns = buffer.getText()
                    if (pronouns.length > TeamMessage.MAX_PRONOUNS_LENGTH || (pronouns.isNotEmpty() && pronouns.isBlank())) return null
                    TeamMessage.Status(member, at, name, busy, pronouns.ifEmpty { null })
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
