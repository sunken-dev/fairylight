package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Plaintext form of a [TeamMessage]: kind | fields (a sighting starts with its 8-byte id); texts are u8-length UTF-8. Decrypted bytes
 * still come from other phones, so [decode] returns null for anything malformed and never throws.
 */
object TeamCodec {
    private const val KIND_SIGHTING: Byte = 1
    private const val KIND_RESOLVED: Byte = 2
    private const val NO_WHO: Byte = 0
    private const val HAS_WHO: Byte = 1

    fun encodeOrNull(message: TeamMessage): ByteArray? = try {
        encode(message)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun encode(message: TeamMessage): ByteArray {
        val buffer = ByteBuffer.allocate(512)
        when (message) {
            is TeamMessage.Sighting -> {
                require(message.zone.value in 0..255) { "Zone out of range" }
                buffer.put(KIND_SIGHTING).putLong(message.id.value).put(message.zone.value.toByte())
                if (message.who == null) {
                    buffer.put(NO_WHO)
                } else {
                    require(message.who.isNotBlank() && message.who.length <= TeamMessage.MAX_WHO_LENGTH) { "Bad who" }
                    buffer.put(HAS_WHO).putText(message.who)
                }
                buffer.putName(message.reporter)
            }
            is TeamMessage.AlertResolved -> buffer.put(KIND_RESOLVED).putLong(message.alertId.value).putName(message.by)
        }
        return buffer.array().copyOf(buffer.position())
    }

    fun decode(bytes: ByteArray): TeamMessage? {
        val buffer = ByteBuffer.wrap(bytes)
        return try {
            val message = when (buffer.get()) {
                KIND_SIGHTING -> {
                    val id = MessageId(buffer.getLong())
                    val zone = ZoneId(buffer.get().toInt() and 0xFF)
                    val who = when (buffer.get()) {
                        NO_WHO -> null
                        HAS_WHO -> buffer.getText().takeIf { it.isNotBlank() && it.length <= TeamMessage.MAX_WHO_LENGTH } ?: return null
                        else -> return null
                    }
                    TeamMessage.Sighting(id, who, zone, buffer.getName() ?: return null)
                }
                KIND_RESOLVED -> TeamMessage.AlertResolved(MessageId(buffer.getLong()), buffer.getName() ?: return null)
                else -> return null
            }
            if (buffer.hasRemaining()) null else message
        } catch (_: BufferUnderflowException) {
            null
        }
    }

    private fun ByteBuffer.putName(name: String): ByteBuffer {
        require(name.isNotBlank() && name.length <= TeamMessage.MAX_NAME_LENGTH) { "Bad name" }
        return putText(name)
    }

    private fun ByteBuffer.getName(): String? = getText().takeIf { it.isNotBlank() && it.length <= TeamMessage.MAX_NAME_LENGTH }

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
}
