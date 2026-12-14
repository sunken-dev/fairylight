package fairylight.core.ble

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.ZoneId
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Always on: who is here, for which event, and a fingerprint of the messages this phone holds.
 * Anchors (team phones at fixed spots) also name their zone; it is an unauthenticated hint.
 */
data class PresenceAdvert(val peer: PeerId, val eventTag: Short, val digest: Int, val ownAlertOpen: Boolean, val anchorZone: ZoneId? = null)

/** The fast path: a guest alert small enough for an advertisement, repeated by every phone that hears it. */
data class AlertAdvert(val alertId: MessageId, val zone: ZoneId?, val hops: Int, val eventTag: Short)

/** The 13-byte service-data payloads of Fairylight advertisements. Foreign bytes decode to null. */
object Adverts {
    const val SIZE = 13
    private const val KIND_PRESENCE: Byte = 0xF1.toByte()
    private const val KIND_ALERT: Byte = 0xF2.toByte()
    private const val FLAG_ALERT_OPEN = 1
    private const val FLAG_ANCHOR = 2
    private const val NO_ZONE = 0xFF

    fun encode(advert: PresenceAdvert): ByteArray = ByteBuffer.allocate(SIZE)
        .put(KIND_PRESENCE)
        .putInt(advert.peer.value)
        .putShort(advert.eventTag)
        .putInt(advert.digest)
        .put(((if (advert.ownAlertOpen) FLAG_ALERT_OPEN else 0) or (if (advert.anchorZone != null) FLAG_ANCHOR else 0)).toByte())
        .put(advert.anchorZone?.let { require(it.value in 0..254) { "Zone out of range" }; (it.value + 1).toByte() } ?: 0)
        .array()

    fun encode(advert: AlertAdvert): ByteArray = ByteBuffer.allocate(SIZE)
        .put(KIND_ALERT)
        .putLong(advert.alertId.value)
        .put((advert.zone?.value ?: NO_ZONE).toByte())
        .put(advert.hops.coerceIn(0, 255).toByte())
        .putShort(advert.eventTag)
        .array()

    fun decode(bytes: ByteArray): Any? {
        if (bytes.size != SIZE) return null
        val buffer = ByteBuffer.wrap(bytes)
        return when (buffer.get()) {
            KIND_PRESENCE -> {
                val peer = PeerId(buffer.getInt())
                val tag = buffer.getShort()
                val digest = buffer.getInt()
                val flags = buffer.get().toInt()
                val zoneByte = buffer.get().toInt() and 0xFF
                val anchor = flags and FLAG_ANCHOR != 0
                when {
                    flags and (FLAG_ALERT_OPEN or FLAG_ANCHOR).inv() != 0 -> null
                    anchor != (zoneByte != 0) -> null
                    else -> PresenceAdvert(peer, tag, digest, flags and FLAG_ALERT_OPEN != 0, if (anchor) ZoneId(zoneByte - 1) else null)
                }
            }
            KIND_ALERT -> {
                val id = MessageId(buffer.getLong())
                val zone = buffer.get().toInt() and 0xFF
                val hops = buffer.get().toInt() and 0xFF
                AlertAdvert(id, if (zone == NO_ZONE) null else ZoneId(zone), hops, buffer.getShort())
            }
            else -> null
        }
    }
}

/** A short tag of the event id in advertisements (debug screen, preferring peers of the same event); 0 = no event. */
fun eventTag(eventId: EventId?): Short {
    if (eventId == null) return 0
    val folded = (eventId.value xor (eventId.value ushr 16)) and 0xFFFF
    return (if (folded == 0) 1 else folded).toShort()
}

/** Order-independent fingerprint of a set of message ids: equal digests mean nothing to sync. */
fun digestOf(ids: Collection<MessageId>): Int {
    val sha = MessageDigest.getInstance("SHA-256")
    val buffer = ByteBuffer.allocate(Long.SIZE_BYTES)
    ids.map { it.value }.sorted().forEach {
        buffer.clear()
        sha.update(buffer.putLong(it).array())
    }
    return ByteBuffer.wrap(sha.digest()).getInt()
}
