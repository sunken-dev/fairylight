package fairylight.core.ble

import fairylight.core.Envelope
import fairylight.core.MessageId
import fairylight.core.wire.EnvelopeCodec
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Pull sync over one GATT exchange. The connecting phone sends the ids of its newest
 * messages (capped); the other phone answers with those of its own newest messages that
 * are missing (urgent first, then newest), cut to a byte budget. Malformed framing yields
 * null / an empty list; single envelopes this version cannot read are skipped.
 */
object SyncProtocol {
    fun request(ids: List<MessageId>): ByteArray {
        val capped = ids.take(MeshTiming.SYNC_MAX_IDS)
        val buffer = ByteBuffer.allocate(2 + capped.size * Long.SIZE_BYTES).putShort(capped.size.toShort())
        capped.forEach { buffer.putLong(it.value) }
        return buffer.array()
    }

    fun parseRequest(bytes: ByteArray): Set<MessageId>? {
        if (bytes.size < 2) return null
        val buffer = ByteBuffer.wrap(bytes)
        val count = buffer.getShort().toInt() and 0xFFFF
        if (count > MeshTiming.SYNC_MAX_IDS || bytes.size != 2 + count * Long.SIZE_BYTES) return null
        return List(count) { MessageId(buffer.getLong()) }.toSet()
    }

    fun response(envelopes: List<Envelope>, maxBytes: Int = MeshTiming.SYNC_MAX_RESPONSE_BYTES): ByteArray {
        val encoded = mutableListOf<ByteArray>()
        var size = 2
        for (env in envelopes) {
            val bytes = EnvelopeCodec.encodeOrNull(env) ?: continue
            if (size + 2 + bytes.size > maxBytes || encoded.size == 0xFFFF) break
            encoded += bytes
            size += 2 + bytes.size
        }
        val buffer = ByteBuffer.allocate(size).putShort(encoded.size.toShort())
        encoded.forEach { buffer.putShort(it.size.toShort()).put(it) }
        return buffer.array()
    }

    fun parseResponse(bytes: ByteArray): List<Envelope> = try {
        val buffer = ByteBuffer.wrap(bytes)
        val count = buffer.getShort().toInt() and 0xFFFF
        if (count > buffer.remaining() / 2) throw BufferUnderflowException()
        // Envelopes this version does not understand (a newer phone) are skipped, not fatal.
        val envelopes = List(count) {
            val length = buffer.getShort().toInt() and 0xFFFF
            if (length > buffer.remaining()) throw BufferUnderflowException()
            EnvelopeCodec.decode(ByteArray(length).also { buffer.get(it) })
        }.filterNotNull()
        if (buffer.hasRemaining()) emptyList() else envelopes
    } catch (_: BufferUnderflowException) {
        emptyList()
    }
}
