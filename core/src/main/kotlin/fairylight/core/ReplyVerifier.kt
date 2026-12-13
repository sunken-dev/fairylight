package fairylight.core

/** Checks that a reply was signed with the event's signing key. */
fun interface ReplyVerifier {
    fun verify(reply: AlertReply, eventId: EventId?): Boolean
}
