package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId

/** What team phones tell each other, readable only with the team key. */
sealed interface TeamMessage {
    /**
     * Someone suspicious was seen: [who] in the event's guest identity, null when unknown. [id] is
     * random and inside the encryption, so a copy re-sent in a new envelope is recognised as the same report.
     */
    data class Sighting(val id: MessageId, val who: String?, val zone: ZoneId, val reporter: String) : TeamMessage

    /** A team member closed a guest alert. */
    data class AlertResolved(val alertId: MessageId, val by: String) : TeamMessage

    companion object {
        const val MAX_WHO_LENGTH = 40
        /** A team member as shown to the others: name, optionally with pronouns. */
        const val MAX_NAME_LENGTH = 40
    }
}
