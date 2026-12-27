package fairylight.sunken.dev.event

import com.google.crypto.tink.Aead
import fairylight.core.EventId
import fairylight.core.HeldMessage
import fairylight.core.wire.EnvelopeCodec
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * Every message of tonight's event this phone sent, received or passes on, kept across restarts and
 * deleted with the event. One file, encrypted with the key for data at rest; without a key nothing
 * is kept. Messages age while the app is stopped, by the wall clock.
 */
class MessageStore(private val file: File, aead: Lazy<Aead?>, private val wallClock: () -> Long) {
    private val aead by aead
    private val tmpFile = File(file.parentFile, file.name + ".tmp")

    class Kept(val event: EventId, val messages: List<HeldMessage>)

    /** Null when nothing is kept; a file that cannot be decrypted or understood is deleted. */
    @Synchronized
    fun load(): Kept? {
        val aead = aead
        if (aead == null || !file.exists()) return null
        return try {
            decode(aead.decrypt(file.readBytes(), ASSOCIATED_DATA))
        } catch (_: GeneralSecurityException) {
            clear()
            null
        } catch (_: java.io.EOFException) {
            clear()
            null
        } catch (_: IOException) {
            null
        }
    }

    /** Replaces what is kept; false when it could not be written, and what was kept before stays. */
    @Synchronized
    fun save(event: EventId, messages: List<HeldMessage>): Boolean {
        val aead = aead ?: return true
        val written = try {
            tmpFile.writeBytes(aead.encrypt(encode(event, messages), ASSOCIATED_DATA))
            tmpFile.renameTo(file)
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IOException) {
            false
        }
        if (!written) tmpFile.delete()
        return written
    }

    @Synchronized
    fun clear() {
        file.delete()
        tmpFile.delete()
    }

    /** Event id and time of writing, then for each message whether it is this phone's own, its length and its form on the air. */
    private fun encode(event: EventId, messages: List<HeldMessage>): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(event.value)
            out.writeLong(wallClock())
            messages.forEach { message ->
                val encoded = EnvelopeCodec.encodeOrNull(message.envelope) ?: return@forEach
                out.writeBoolean(message.own)
                out.writeShort(encoded.size)
                out.write(encoded)
            }
        }
        return bytes.toByteArray()
    }

    private fun decode(plain: ByteArray): Kept {
        val input = DataInputStream(plain.inputStream())
        val event = EventId(input.readInt())
        val away = (wallClock() - input.readLong()).coerceAtLeast(0)
        val messages = ArrayList<HeldMessage>()
        while (input.available() > 0) {
            val own = input.readBoolean()
            val encoded = ByteArray(input.readUnsignedShort()).also(input::readFully)
            val envelope = EnvelopeCodec.decode(encoded) ?: continue
            messages += HeldMessage(envelope.copy(ageMillis = envelope.ageMillis + away), own)
        }
        return Kept(event, messages)
    }

    companion object {
        /** Messages arriving within this time cost one write; stopping the app in it loses them. */
        const val WRITE_DELAY_MILLIS = 1_000L
        const val MAX_RETRY_DELAY_MILLIS = 60_000L

        private val ASSOCIATED_DATA = "fairylight-messages".encodeToByteArray()
    }
}
