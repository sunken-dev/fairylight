package fairylight.core.event

import fairylight.core.EventId
import fairylight.core.ZoneId
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * The two public keys of a beacon, raw as other hardware has them too: [signKey] (Ed25519) checks
 * what the beacon says, [sealKey] (X25519) seals what only this beacon may read.
 */
class BeaconKeys(val signKey: ByteArray, val sealKey: ByteArray) {
    init {
        require(signKey.size == KEY_BYTES && sealKey.size == KEY_BYTES) { "Beacon keys have $KEY_BYTES bytes" }
    }

    /** What the network map and messages call this beacon; it follows from the keys, so no other beacon can take it. */
    val id: Long = ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(signKey + sealKey)).getLong()

    override fun equals(other: Any?): Boolean = other is BeaconKeys && signKey.contentEquals(other.signKey) && sealKey.contentEquals(other.sealKey)

    override fun hashCode(): Int = id.hashCode()

    override fun toString(): String = "BeaconKeys(id=$id)"

    companion object {
        const val KEY_BYTES = 32
        const val SIGNATURE_BYTES = 64
    }
}

/** A beacon's keys with their private parts, raw; only the beacon keeps them. */
class BeaconPrivateKeys(val public: BeaconKeys, val signPrivate: ByteArray, val sealPrivate: ByteArray) {
    init {
        require(signPrivate.size == BeaconKeys.KEY_BYTES && sealPrivate.size == BeaconKeys.KEY_BYTES) { "Beacon keys have ${BeaconKeys.KEY_BYTES} bytes" }
    }

    override fun equals(other: Any?): Boolean =
        other is BeaconPrivateKeys && public == other.public && signPrivate.contentEquals(other.signPrivate) && sealPrivate.contentEquals(other.sealPrivate)

    override fun hashCode(): Int = public.hashCode()

    override fun toString(): String = "BeaconPrivateKeys(id=${public.id})"
}

/** Everything a beacon has: what the team told it and its own keys; no key of the team. */
data class Beacon(val setup: BeaconSetup, val keys: BeaconPrivateKeys)

/**
 * What a team phone tells a beacon: the event with its public keys, and where the beacon stands.
 * [pass] is the event's signature over the beacon's keys (see [BeaconSigning.pass]), which the beacon
 * shows with every report; [signature] is the event's signature over all the rest. A new zone is a
 * new setup with a later [atWall] (the team phone's clock).
 */
data class BeaconSetup(
    val eventId: EventId,
    val name: String,
    val expiresAtMillis: Long,
    val heartbeatMinutes: Int,
    val zone: ZoneId,
    val zoneName: String,
    val atWall: Long,
    val verifyKey: ByteArray,
    val wristKey: ByteArray,
    val beacon: BeaconKeys,
    val pass: ByteArray,
    val signature: ByteArray,
) {
    /** The event as this beacon knows it: without the list of zones, of which it only knows its own. */
    val event: EventInfo
        get() = EventInfo(eventId, name, createdAtMillis = 0, expiresAtMillis, version = 1, zones = emptyList(), publicAlerts = false, heartbeatMinutes = heartbeatMinutes)

    /** Whether [other] is of the same event with the same keys; a beacon never changes its event on its own. */
    fun isOfSameEvent(other: BeaconSetup): Boolean =
        eventId == other.eventId && verifyKey.contentEquals(other.verifyKey) && wristKey.contentEquals(other.wristKey)

    /** What [signature] covers: everything else. */
    fun signedBytes(): ByteArray = SIGNING_CONTEXT + content()

    fun encode(): ByteArray {
        require(signature.size == BeaconKeys.SIGNATURE_BYTES) { "Bad signature" }
        return content() + signature
    }

    private fun content(): ByteArray {
        val nameBytes = name.encodeToByteArray()
        val zoneBytes = zoneName.encodeToByteArray()
        requireValid()
        return ByteBuffer.allocate(FIXED_BYTES + nameBytes.size + zoneBytes.size + verifyKey.size + wristKey.size)
            .put(VERSION).putInt(eventId.value).putLong(expiresAtMillis).put(heartbeatMinutes.toByte())
            .put(zone.value.toByte()).putLong(atWall)
            .putBlob(nameBytes).putBlob(zoneBytes).putBlob(verifyKey).putBlob(wristKey)
            .put(beacon.signKey).put(beacon.sealKey).put(pass)
            .array()
    }

    private fun requireValid() {
        require(name.isNotBlank() && name.length <= EventInfo.MAX_NAME_LENGTH) { "Bad name" }
        require(zoneName.isNotBlank() && zoneName.length <= EventInfo.MAX_ZONE_LENGTH) { "Bad zone name" }
        require(zone.value in 0 until EventInfo.MAX_ZONES) { "Zone out of range" }
        require(heartbeatMinutes in EventInfo.HEARTBEAT_MINUTES) { "Heartbeat interval out of range" }
        require(expiresAtMillis > 0) { "Impossible expiry" }
        require(verifyKey.size in 1..MAX_KEY_BYTES && wristKey.size in 1..MAX_KEY_BYTES) { "Key size out of range" }
        require(pass.size == BeaconKeys.SIGNATURE_BYTES) { "Bad pass" }
    }

    override fun equals(other: Any?): Boolean =
        other is BeaconSetup && content().contentEquals(other.content()) && signature.contentEquals(other.signature)

    override fun hashCode(): Int = beacon.hashCode() * 31 + atWall.hashCode()

    override fun toString(): String = "BeaconSetup(event=${eventId.value}, zone=${zone.value}, beacon=${beacon.id})"

    companion object {
        private const val VERSION: Byte = 1
        private const val MAX_KEY_BYTES = 128
        private const val FIXED_BYTES = 1 + 4 + 8 + 1 + 1 + 8 + 4 * 2 + 2 * BeaconKeys.KEY_BYTES + BeaconKeys.SIGNATURE_BYTES
        private val SIGNING_CONTEXT = "FLBS".encodeToByteArray()

        /** Null for anything malformed; whether it is genuine is for its signatures to say. */
        fun decode(bytes: ByteArray): BeaconSetup? = try {
            val buffer = ByteBuffer.wrap(bytes)
            if (buffer.get() != VERSION) {
                null
            } else {
                val eventId = EventId(buffer.getInt())
                val expires = buffer.getLong()
                val heartbeat = buffer.get().toInt()
                val zone = ZoneId(buffer.get().toInt() and 0xFF)
                val at = buffer.getLong()
                BeaconSetup(
                    eventId, name = buffer.getBlob().decodeToString(), expires, heartbeat, zone, zoneName = buffer.getBlob().decodeToString(), at,
                    verifyKey = buffer.getBlob(), wristKey = buffer.getBlob(),
                    beacon = BeaconKeys(buffer.take(BeaconKeys.KEY_BYTES), buffer.take(BeaconKeys.KEY_BYTES)),
                    pass = buffer.take(BeaconKeys.SIGNATURE_BYTES), signature = buffer.take(BeaconKeys.SIGNATURE_BYTES),
                ).also { it.requireValid() }.takeUnless { buffer.hasRemaining() }
            }
        } catch (_: BufferUnderflowException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

/** The bytes under the signatures of a beacon's messages; each kind starts differently, so none passes for another. */
object BeaconSigning {
    /** Signed by the event: these keys belong to one of its beacons. */
    fun pass(eventId: EventId, beacon: BeaconKeys): ByteArray =
        "FLBP".encodeToByteArray() + eventId.bytes() + beacon.signKey + beacon.sealKey

    /** Signed by the beacon: it says [message] (a team message, see TeamCodec) at this event. */
    fun report(eventId: EventId, message: ByteArray): ByteArray = "FLBR".encodeToByteArray() + eventId.bytes() + message

    private fun EventId.bytes(): ByteArray = ByteBuffer.allocate(Int.SIZE_BYTES).putInt(value).array()
}

/** What a beacon's report holds once a team phone has opened it: who says it, the event's [pass] for that beacon, and the signed [message]. */
class BeaconReportContent(val beacon: BeaconKeys, val pass: ByteArray, val signature: ByteArray, val message: ByteArray) {
    init {
        require(pass.size == BeaconKeys.SIGNATURE_BYTES && signature.size == BeaconKeys.SIGNATURE_BYTES) { "Bad signature" }
    }

    fun encode(): ByteArray = beacon.signKey + beacon.sealKey + pass + signature + message

    override fun equals(other: Any?): Boolean = other is BeaconReportContent && encode().contentEquals(other.encode())

    override fun hashCode(): Int = encode().contentHashCode()

    companion object {
        private const val HEADER_BYTES = 2 * BeaconKeys.KEY_BYTES + 2 * BeaconKeys.SIGNATURE_BYTES

        fun decode(bytes: ByteArray): BeaconReportContent? {
            if (bytes.size < HEADER_BYTES) return null
            val buffer = ByteBuffer.wrap(bytes)
            return BeaconReportContent(
                BeaconKeys(buffer.take(BeaconKeys.KEY_BYTES), buffer.take(BeaconKeys.KEY_BYTES)),
                pass = buffer.take(BeaconKeys.SIGNATURE_BYTES), signature = buffer.take(BeaconKeys.SIGNATURE_BYTES),
                message = buffer.take(buffer.remaining()),
            )
        }
    }
}

private fun ByteBuffer.take(count: Int): ByteArray = ByteArray(count).also { get(it) }

private fun ByteBuffer.putBlob(bytes: ByteArray): ByteBuffer = putShort(bytes.size.toShort()).put(bytes)

private fun ByteBuffer.getBlob(): ByteArray {
    val length = getShort().toInt() and 0xFFFF
    if (length > remaining()) throw BufferUnderflowException()
    return take(length)
}
