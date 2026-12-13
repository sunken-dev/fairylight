package fairylight.core

import java.nio.ByteBuffer

/**
 * Checks that a reply was signed with the event's signing key. Implementations must
 * bind the signature to the alert id, the reply kind and the phone's own event, and must
 * not trust [eventId], which is only what the envelope claims.
 */
fun interface ReplyVerifier {
    fun verify(reply: AlertReply, eventId: EventId?): Boolean
}

/** The exact bytes a team phone signs for a reply: binds the event, the alert and the kind. */
fun replySigningBytes(eventId: EventId, alertId: MessageId, kind: ReplyKind): ByteArray =
    ByteBuffer.allocate(SIGNING_PREFIX.size + Int.SIZE_BYTES + Long.SIZE_BYTES + 1)
        .put(SIGNING_PREFIX)
        .putInt(eventId.value)
        .putLong(alertId.value)
        .put(kind.ordinal.toByte())
        .array()

private val SIGNING_PREFIX = "FLR1".encodeToByteArray()
