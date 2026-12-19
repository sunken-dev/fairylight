package fairylight.core.find

import fairylight.core.EventId
import fairylight.core.MessageId
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/** The controller's ranging parameters, signed by the team phone; equality compares array contents. */
class UwbRequest(
    val alertId: MessageId,
    val controllerAddress: ByteArray,
    val channel: Int,
    val preambleIndex: Int,
    val sessionId: Int,
    val sessionKey: ByteArray,
    val signature: ByteArray,
) {
    fun copy(
        alertId: MessageId = this.alertId,
        controllerAddress: ByteArray = this.controllerAddress,
        channel: Int = this.channel,
        preambleIndex: Int = this.preambleIndex,
        sessionId: Int = this.sessionId,
        sessionKey: ByteArray = this.sessionKey,
        signature: ByteArray = this.signature,
    ) = UwbRequest(alertId, controllerAddress, channel, preambleIndex, sessionId, sessionKey, signature)

    override fun equals(other: Any?): Boolean =
        other is UwbRequest && alertId == other.alertId && controllerAddress.contentEquals(other.controllerAddress) &&
            channel == other.channel && preambleIndex == other.preambleIndex && sessionId == other.sessionId &&
            sessionKey.contentEquals(other.sessionKey) && signature.contentEquals(other.signature)

    override fun hashCode(): Int {
        var result = alertId.hashCode()
        result = 31 * result + controllerAddress.contentHashCode()
        result = 31 * result + channel
        result = 31 * result + preambleIndex
        result = 31 * result + sessionId
        result = 31 * result + sessionKey.contentHashCode()
        return 31 * result + signature.contentHashCode()
    }
}

sealed interface UwbAnswer {
    class Accepted(val controleeAddress: ByteArray) : UwbAnswer {
        override fun equals(other: Any?): Boolean = other is Accepted && controleeAddress.contentEquals(other.controleeAddress)

        override fun hashCode(): Int = controleeAddress.contentHashCode()
    }

    data object Busy : UwbAnswer

    data object Refused : UwbAnswer
}

/**
 * The UWB ranging handshake carried over the GATT sync exchange. The first byte of a sync request
 * tells the kind: [FORMAT] is a UWB request, `SyncProtocol.FORMAT` a pull. Parsing is strict: a
 * wrong format byte, a truncation or trailing bytes yield null.
 *
 * Request = format | alertId(8) | address length(1) + bytes | channel(1) | preamble(1) |
 * sessionId(4) | key length(1) + bytes | signature length(1) + bytes.
 * Answer = format | kind(1: accepted, 2: busy, 3: refused) [| address length(1) + bytes].
 * Every encoder refuses a field that does not fit its bytes instead of cutting it short.
 */
object UwbHandshake {
    const val FORMAT: Byte = 0x55

    /** Static STS session key info: two bytes vendor id and six bytes STS IV (androidx.core.uwb RangingParameters). */
    const val SESSION_KEY_BYTES = 8
    private const val ACCEPTED: Byte = 1
    private const val BUSY: Byte = 2
    private const val REFUSED: Byte = 3
    private val SIGNING_PREFIX = "fairylight-uwb-1".toByteArray(Charsets.US_ASCII)

    fun request(r: UwbRequest): ByteArray = ByteBuffer.allocate(size(r, withSignature = true))
        .put(FORMAT)
        .putFields(r)
        .putBlock(r.signature)
        .array()

    fun parseRequest(bytes: ByteArray): UwbRequest? = try {
        val buffer = ByteBuffer.wrap(bytes)
        if (buffer.get() != FORMAT) {
            null
        } else {
            val alertId = MessageId(buffer.getLong())
            val address = buffer.getBlock()
            val channel = buffer.get().toInt() and 0xFF
            val preamble = buffer.get().toInt() and 0xFF
            val sessionId = buffer.getInt()
            val key = buffer.getBlock()
            val signature = buffer.getBlock()
            if (buffer.hasRemaining()) null else UwbRequest(alertId, address, channel, preamble, sessionId, key, signature)
        }
    } catch (_: BufferUnderflowException) {
        null
    }

    fun answer(a: UwbAnswer): ByteArray = when (a) {
        is UwbAnswer.Accepted -> ByteBuffer.allocate(2 + 1 + a.controleeAddress.size).put(FORMAT).put(ACCEPTED).putBlock(a.controleeAddress).array()
        UwbAnswer.Busy -> byteArrayOf(FORMAT, BUSY)
        UwbAnswer.Refused -> byteArrayOf(FORMAT, REFUSED)
    }

    fun parseAnswer(bytes: ByteArray): UwbAnswer? = try {
        val buffer = ByteBuffer.wrap(bytes)
        if (buffer.get() != FORMAT) {
            null
        } else {
            val answer = when (buffer.get()) {
                ACCEPTED -> UwbAnswer.Accepted(buffer.getBlock())
                BUSY -> UwbAnswer.Busy
                REFUSED -> UwbAnswer.Refused
                else -> null
            }
            if (buffer.hasRemaining()) null else answer
        }
    } catch (_: BufferUnderflowException) {
        null
    }

    /** What the team phone signs: a fixed label, the event and every request field but the signature. */
    fun signingBytes(eventId: EventId, r: UwbRequest): ByteArray =
        ByteBuffer.allocate(SIGNING_PREFIX.size + Int.SIZE_BYTES + size(r, withSignature = false) - 1)
            .put(SIGNING_PREFIX)
            .putInt(eventId.value)
            .putFields(r)
            .array()

    private fun size(r: UwbRequest, withSignature: Boolean): Int =
        1 + Long.SIZE_BYTES + 1 + r.controllerAddress.size + 2 + Int.SIZE_BYTES + 1 + r.sessionKey.size +
            if (withSignature) 1 + r.signature.size else 0

    private fun ByteBuffer.putFields(r: UwbRequest): ByteBuffer {
        require(r.channel in 0..255 && r.preambleIndex in 0..255) { "channel and preamble index must fit one byte" }
        return putLong(r.alertId.value)
            .putBlock(r.controllerAddress)
            .put(r.channel.toByte())
            .put(r.preambleIndex.toByte())
            .putInt(r.sessionId)
            .putBlock(r.sessionKey)
    }

    private fun ByteBuffer.putBlock(block: ByteArray): ByteBuffer {
        require(block.size <= 255) { "a block holds at most 255 bytes" }
        return put(block.size.toByte()).put(block)
    }

    private fun ByteBuffer.getBlock(): ByteArray {
        val length = get().toInt() and 0xFF
        if (remaining() < length) throw BufferUnderflowException()
        return ByteArray(length).also { get(it) }
    }
}
