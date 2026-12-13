package fairylight.core.ble

import java.io.ByteArrayOutputStream

/**
 * Splits a payload into GATT-sized frames and puts it back together. Frame = seq(u16) |
 * last(1) | data. A gap, duplicate, oversize or garbage frame drops the whole message;
 * the next message must start again at seq 0.
 */
object Framing {
    private const val HEADER = 3
    private const val ATT_HEADER = 3
    private const val MAX_ATTRIBUTE = 512
    private const val MIN_MTU = 23

    /**
     * Frame size for a negotiated MTU. Android 14+ always negotiates 517, but a single
     * attribute value may not exceed 512 bytes.
     */
    fun frameSize(mtu: Int): Int = (mtu.coerceAtLeast(MIN_MTU) - ATT_HEADER).coerceAtMost(MAX_ATTRIBUTE)

    fun split(payload: ByteArray, chunk: Int): List<ByteArray> {
        require(chunk > HEADER) { "Chunk too small" }
        val data = chunk - HEADER
        val count = maxOf(1, (payload.size + data - 1) / data)
        require(count <= 0xFFFF) { "Payload too large" }
        return List(count) { i ->
            val part = payload.copyOfRange(i * data, minOf(payload.size, (i + 1) * data))
            byteArrayOf((i shr 8).toByte(), i.toByte(), if (i == count - 1) 1 else 0) + part
        }
    }

    class Reassembler(private val maxBytes: Int) {
        private val buffer = ByteArrayOutputStream()
        private var expected = 0
        private var broken = false

        /** The complete payload once the last frame arrived; otherwise null. */
        fun add(frame: ByteArray): ByteArray? {
            if (frame.size < HEADER) return fail()
            val seq = ((frame[0].toInt() and 0xFF) shl 8) or (frame[1].toInt() and 0xFF)
            val last = frame[2].toInt()
            if (last !in 0..1) return fail()
            if (broken) {
                if (seq != 0) return null
                broken = false
                reset()
            }
            if (seq == 0 && expected != 0) reset()
            if (seq != expected) return fail()
            if (buffer.size() + frame.size - HEADER > maxBytes) return fail()
            buffer.write(frame, HEADER, frame.size - HEADER)
            expected++
            if (last == 0) return null
            return buffer.toByteArray().also { reset() }
        }

        private fun fail(): ByteArray? {
            reset()
            broken = true
            return null
        }

        private fun reset() {
            buffer.reset()
            expected = 0
        }
    }
}
