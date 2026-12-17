package fairylight.core.ble

import fairylight.core.Envelope
import fairylight.core.MessageId
import fairylight.core.wire.EnvelopeCodec
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Pull sync over one GATT exchange. The connecting phone sends a Bloom filter of its newest
 * message ids (capped); the other phone answers with those of its own newest messages the filter
 * does not hold (urgent first, then newest), cut to a byte budget. Malformed framing yields
 * null / an empty list; single envelopes this version cannot read are skipped.
 *
 * Request = format(1) | salt(4) | filter bits, 10 bits per id: at most 645 bytes, where the plain
 * 8-byte ids would take 4 KB. The filter mistakes about 1 % of the other ids for held ones; the random salt of
 * each request makes those mistakes different every time, and [SyncScheduler] pulls a few times
 * while digests differ, so a message hidden once arrives with a later pull.
 */
object SyncProtocol {
    const val FORMAT: Byte = 2
    private const val HEADER = 1 + Int.SIZE_BYTES
    private const val BITS_PER_ID = 10
    private const val HASHES = 7
    const val MAX_REQUEST_BYTES = HEADER + (MeshTiming.SYNC_MAX_IDS * BITS_PER_ID + 7) / 8

    /** [salt] must be random per request, so a mistaken id is not mistaken again next time. */
    fun request(ids: List<MessageId>, salt: Int): ByteArray {
        val capped = ids.take(MeshTiming.SYNC_MAX_IDS)
        val filter = IdFilter(salt, ByteArray((capped.size * BITS_PER_ID + 7) / 8))
        capped.forEach(filter::add)
        return ByteBuffer.allocate(HEADER + filter.bits.size).put(FORMAT).putInt(salt).put(filter.bits).array()
    }

    fun parseRequest(bytes: ByteArray): IdFilter? {
        if (bytes.size < HEADER || bytes.size > MAX_REQUEST_BYTES || bytes[0] != FORMAT) return null
        val buffer = ByteBuffer.wrap(bytes, 1, Int.SIZE_BYTES)
        return IdFilter(buffer.getInt(), bytes.copyOfRange(HEADER, bytes.size))
    }

    /** The ids a sync request holds, as a Bloom filter: never misses a held id, sometimes claims one it does not hold. */
    class IdFilter internal constructor(private val salt: Int, internal val bits: ByteArray) {
        private val size = bits.size.toLong() * 8

        internal fun add(id: MessageId) {
            for (position in positions(id)) {
                val index = (position / 8).toInt()
                bits[index] = (bits[index].toInt() or (1 shl (position % 8).toInt())).toByte()
            }
        }

        fun mightHold(id: MessageId): Boolean = size > 0 && positions(id).all { bits[(it / 8).toInt()].toInt() and (1 shl (it % 8).toInt()) != 0 }

        /** Double hashing over one salted 64-bit mix of the id. */
        private fun positions(id: MessageId): Sequence<Long> {
            val hash = mix(id.value xor mix(salt.toLong()))
            val first = hash ushr 32
            val step = (hash and 0xFFFF_FFFFL) or 1L
            return (0 until HASHES).asSequence().map { (first + it * step) % size }
        }

        /** MurmurHash3's 64-bit finaliser. */
        private fun mix(value: Long): Long {
            var h = value
            h = (h xor (h ushr 33)) * -0xae502812aa7333L
            h = (h xor (h ushr 33)) * -0x3b314601e57a13adL
            return h xor (h ushr 33)
        }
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
