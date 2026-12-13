package fairylight.core

/**
 * Checks that a reply was signed with the event's signing key. Implementations must
 * bind the signature to the alert id, the reply kind and the phone's own event, and must
 * not trust [eventId], which is only what the envelope claims.
 */
fun interface ReplyVerifier {
    fun verify(reply: AlertReply, eventId: EventId?): Boolean
}
