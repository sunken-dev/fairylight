package fairylight.core.aware

enum class FrameKind(val code: Int) {
    PRESENCE(1),
    PUSH(2),
    REQUEST(3),
    RESPONSE(4),
}

class Frame(val kind: FrameKind, val transfer: Int, val seq: Int, val last: Boolean, val data: ByteArray)

/**
 * Cuts a payload into Wi-Fi Aware messages and parses them back. Message = (0xA0 or kind) |
 * transfer(u16, big-endian) | seq(u8) | last(1 = last frame) | data. A first byte that is
 * not one of ours is not a frame.
 */
object AwareFrames {
    const val HEADER = 5
    private const val TAG = 0xA0
    private const val MAX_FRAMES = 256

    fun split(kind: FrameKind, transfer: Int, payload: ByteArray, maxMessageBytes: Int): List<ByteArray> {
        require(transfer in 0..0xFFFF) { "Transfer id out of range" }
        require(maxMessageBytes > HEADER) { "Message size too small" }
        val data = maxMessageBytes - HEADER
        val count = maxOf(1, (payload.size + data - 1) / data)
        require(count <= MAX_FRAMES) { "Payload too large" }
        return List(count) { i ->
            val part = payload.copyOfRange(i * data, minOf(payload.size, (i + 1) * data))
            byteArrayOf(
                (TAG or kind.code).toByte(),
                (transfer shr 8).toByte(),
                transfer.toByte(),
                i.toByte(),
                if (i == count - 1) 1 else 0,
            ) + part
        }
    }

    fun parse(message: ByteArray): Frame? {
        if (message.size < HEADER) return null
        val first = message[0].toInt() and 0xFF
        val kind = FrameKind.entries.firstOrNull { TAG or it.code == first } ?: return null
        val last = message[4].toInt()
        if (last !in 0..1) return null
        val transfer = ((message[1].toInt() and 0xFF) shl 8) or (message[2].toInt() and 0xFF)
        return Frame(kind, transfer, message[3].toInt() and 0xFF, last == 1, message.copyOfRange(HEADER, message.size))
    }
}

/**
 * Collects the frames of one transfer (one per peer, kind and transfer id) in any order.
 * Completes once seq 0..last are all held; a seq already held is ignored. A payload over
 * [maxBytes] or frames that contradict each other drop the transfer for good.
 */
class FrameAssembly(private val maxBytes: Int) {
    private val parts = HashMap<Int, ByteArray>()
    private var lastSeq = -1
    private var size = 0
    private var dropped = false

    /** The complete payload on the frame that completes it; otherwise null. */
    fun add(frame: Frame): ByteArray? {
        if (dropped || parts.containsKey(frame.seq)) return null
        if (frame.last) {
            if (lastSeq >= 0 || parts.keys.any { it > frame.seq }) return drop()
            lastSeq = frame.seq
        } else if (lastSeq in 0..frame.seq) {
            return drop()
        }
        size += frame.data.size
        if (size > maxBytes) return drop()
        parts[frame.seq] = frame.data
        if (lastSeq < 0 || parts.size != lastSeq + 1) return null
        val out = ByteArray(size)
        var at = 0
        for (i in 0..lastSeq) {
            val part = parts.getValue(i)
            part.copyInto(out, at)
            at += part.size
        }
        return out
    }

    private fun drop(): ByteArray? {
        dropped = true
        parts.clear()
        size = 0
        return null
    }
}
