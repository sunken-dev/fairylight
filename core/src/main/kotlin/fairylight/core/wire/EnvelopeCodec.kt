package fairylight.core.wire

import fairylight.core.AlertReply
import fairylight.core.BeaconReport
import fairylight.core.BeaconSetupMessage
import fairylight.core.Body
import fairylight.core.CancelProof
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestCancel
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.ReplyKind
import fairylight.core.TeamPayload
import fairylight.core.TeamHeartbeat
import fairylight.core.PublicAlert
import fairylight.core.PublicAlertWithdrawal
import fairylight.core.WristNumber
import fairylight.core.ZoneId
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Binary form of an [Envelope] on the air. Layout: version | id(8) | flags | eventId(4)? |
 * origin(4) | hops(1) | ageSeconds(u32) | bodyType(1) | body. Bytes from other phones are
 * untrusted: [decode] returns null for anything malformed and never throws.
 */
object EnvelopeCodec {
    const val MAX_BYTES = 1_024
    private const val VERSION: Byte = 1
    private const val FLAG_EVENT = 1
    private const val TYPE_ALERT: Byte = 1
    private const val TYPE_REPLY: Byte = 2
    private const val TYPE_WRIST: Byte = 3
    private const val TYPE_TEAM: Byte = 4
    private const val TYPE_PUBLIC: Byte = 5
    private const val TYPE_WITHDRAWAL: Byte = 6
    private const val TYPE_HEARTBEAT: Byte = 7
    private const val TYPE_CANCEL: Byte = 8
    private const val TYPE_BEACON_SETUP: Byte = 9
    private const val TYPE_BEACON_HEARTBEAT: Byte = 10
    private const val TYPE_BEACON_REPORT: Byte = 11
    private const val NO_ZONE = 0xFF
    private const val MAX_AGE_SECONDS = 0xFFFF_FFFFL
    private const val HEADER_MAX = 1 + 8 + 1 + 4 + 4 + 1 + 4

    /** Null when the envelope does not fit into [MAX_BYTES]. */
    fun encodeOrNull(env: Envelope): ByteArray? = try {
        encode(env)
    } catch (_: IllegalArgumentException) {
        null
    }

    fun encode(env: Envelope): ByteArray {
        val bodySize = when (val body = env.body) {
            is GuestAlert -> 1
            is AlertReply -> 10 + body.signature.size
            is WristNumber -> 10 + body.ciphertext.size
            is TeamPayload -> 4 + body.ciphertext.size
            is TeamHeartbeat -> 4 + body.ciphertext.size
            is PublicAlert -> 8 + 2 + body.text.encodeToByteArray().size + 1 + body.signature.size
            is PublicAlertWithdrawal -> 8 + 1 + body.signature.size
            is GuestCancel -> 8 + CancelProof.SECRET_BYTES
            is BeaconSetupMessage -> 8 + 2 + body.ciphertext.size
            is BeaconReport -> 2 + body.ciphertext.size
        }
        require(HEADER_MAX + 1 + bodySize <= MAX_BYTES) { "Envelope too large" }
        val buffer = ByteBuffer.allocate(MAX_BYTES)
        buffer.put(VERSION).putLong(env.id.value)
        buffer.put(if (env.eventId != null) FLAG_EVENT.toByte() else 0)
        env.eventId?.let { buffer.putInt(it.value) }
        buffer.putInt(env.origin.value)
        buffer.put(env.hops.coerceIn(0, 255).toByte())
        buffer.putInt((env.ageMillis / 1_000).coerceIn(0, MAX_AGE_SECONDS).toInt())
        when (val body = env.body) {
            is GuestAlert -> buffer.put(TYPE_ALERT).put((body.zone?.value ?: NO_ZONE).toByte())
            is AlertReply -> {
                require(body.signature.size <= 255) { "Signature too long" }
                buffer.put(TYPE_REPLY).putLong(body.alertId.value).put(body.kind.wire)
                buffer.put(body.signature.size.toByte()).put(body.signature)
            }
            is WristNumber -> {
                require(body.ciphertext.size <= 0xFFFF) { "Ciphertext too long" }
                buffer.put(TYPE_WRIST).putLong(body.alertId.value)
                buffer.putShort(body.ciphertext.size.toShort()).put(body.ciphertext)
            }
            is TeamPayload -> {
                require(body.keyVersion in 1..0xFFFF) { "Team code version out of range" }
                buffer.put(TYPE_TEAM).putShort(body.keyVersion.toShort()).putShort(body.ciphertext.size.toShort()).put(body.ciphertext)
            }
            is TeamHeartbeat -> {
                require(body.keyVersion in 1..0xFFFF) { "Team code version out of range" }
                buffer.put(TYPE_HEARTBEAT).putShort(body.keyVersion.toShort()).putShort(body.ciphertext.size.toShort()).put(body.ciphertext)
            }
            is PublicAlert -> {
                val text = body.text.encodeToByteArray()
                require(body.text.isNotBlank() && body.text.length <= PublicAlert.MAX_TEXT_LENGTH) { "Bad public alert text" }
                require(body.signature.size <= 255) { "Signature too long" }
                buffer.put(TYPE_PUBLIC).putLong(body.atWall).putShort(text.size.toShort()).put(text)
                buffer.put(body.signature.size.toByte()).put(body.signature)
            }
            is GuestCancel -> {
                require(body.secret.size == CancelProof.SECRET_BYTES) { "Bad cancel secret" }
                buffer.put(TYPE_CANCEL).putLong(body.alertId.value).put(body.secret)
            }
            is BeaconSetupMessage -> buffer.put(TYPE_BEACON_SETUP).putLong(body.beaconId).putShort(body.ciphertext.size.toShort()).put(body.ciphertext)
            is BeaconReport -> buffer.put(if (body.shortLived) TYPE_BEACON_HEARTBEAT else TYPE_BEACON_REPORT).putShort(body.ciphertext.size.toShort()).put(body.ciphertext)
            is PublicAlertWithdrawal -> {
                require(body.signature.size <= 255) { "Signature too long" }
                buffer.put(TYPE_WITHDRAWAL).putLong(body.alertId.value).put(body.signature.size.toByte()).put(body.signature)
            }
        }
        return buffer.array().copyOf(buffer.position())
    }

    fun decode(bytes: ByteArray): Envelope? {
        if (bytes.size > MAX_BYTES) return null
        val buffer = ByteBuffer.wrap(bytes)
        return try {
            if (buffer.get() != VERSION) return null
            val id = MessageId(buffer.getLong())
            val flags = buffer.get().toInt()
            if (flags and FLAG_EVENT.inv() != 0) return null
            val eventId = if (flags and FLAG_EVENT != 0) EventId(buffer.getInt()) else null
            val origin = PeerId(buffer.getInt())
            val hops = buffer.get().toInt() and 0xFF
            val ageMillis = (buffer.getInt().toLong() and MAX_AGE_SECONDS) * 1_000
            val body = readBody(buffer) ?: return null
            if (buffer.hasRemaining()) return null
            Envelope(id, eventId, origin, hops, ageMillis, body)
        } catch (_: BufferUnderflowException) {
            null
        }
    }

    private fun readBody(buffer: ByteBuffer): Body? = when (buffer.get()) {
        TYPE_CANCEL -> GuestCancel(MessageId(buffer.getLong()), ByteArray(CancelProof.SECRET_BYTES).also { buffer.get(it) })
        TYPE_ALERT -> {
            val zone = buffer.get().toInt() and 0xFF
            GuestAlert(if (zone == NO_ZONE) null else ZoneId(zone))
        }
        TYPE_REPLY -> {
            val alertId = MessageId(buffer.getLong())
            val wire = buffer.get()
            val kind = ReplyKind.entries.firstOrNull { it.wire == wire }
            val signature = ByteArray(buffer.get().toInt() and 0xFF).also { buffer.get(it) }
            kind?.let { AlertReply(alertId, it, signature) }
        }
        TYPE_WRIST -> {
            val alertId = MessageId(buffer.getLong())
            val length = buffer.getShort().toInt() and 0xFFFF
            if (length > buffer.remaining()) throw BufferUnderflowException()
            WristNumber(alertId, ByteArray(length).also { buffer.get(it) })
        }
        TYPE_TEAM -> {
            val version = buffer.getShort().toInt() and 0xFFFF
            val length = buffer.getShort().toInt() and 0xFFFF
            if (length > buffer.remaining()) throw BufferUnderflowException()
            if (version == 0) return null
            TeamPayload(version, ByteArray(length).also { buffer.get(it) })
        }
        TYPE_HEARTBEAT -> {
            val version = buffer.getShort().toInt() and 0xFFFF
            val length = buffer.getShort().toInt() and 0xFFFF
            if (length > buffer.remaining()) throw BufferUnderflowException()
            if (version == 0) return null
            TeamHeartbeat(version, ByteArray(length).also { buffer.get(it) })
        }
        TYPE_PUBLIC -> {
            val at = buffer.getLong()
            val length = buffer.getShort().toInt() and 0xFFFF
            if (length > buffer.remaining()) throw BufferUnderflowException()
            val text = ByteArray(length).also { buffer.get(it) }.decodeToString()
            val signature = ByteArray(buffer.get().toInt() and 0xFF).also { buffer.get(it) }
            if (text.isBlank() || text.length > PublicAlert.MAX_TEXT_LENGTH) return null
            PublicAlert(at, text, signature)
        }
        TYPE_WITHDRAWAL -> {
            val alertId = MessageId(buffer.getLong())
            PublicAlertWithdrawal(alertId, ByteArray(buffer.get().toInt() and 0xFF).also { buffer.get(it) })
        }
        TYPE_BEACON_SETUP -> BeaconSetupMessage(buffer.getLong(), buffer.getCiphertext())
        TYPE_BEACON_HEARTBEAT -> BeaconReport(shortLived = true, buffer.getCiphertext())
        TYPE_BEACON_REPORT -> BeaconReport(shortLived = false, buffer.getCiphertext())
        else -> null
    }

    private fun ByteBuffer.getCiphertext(): ByteArray {
        val length = getShort().toInt() and 0xFFFF
        if (length > remaining()) throw BufferUnderflowException()
        return ByteArray(length).also { get(it) }
    }
}
