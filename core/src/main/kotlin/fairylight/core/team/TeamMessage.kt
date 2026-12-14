package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId

/** What team phones tell each other, readable only with the team key. */
sealed interface TeamMessage {
    /** Someone suspicious was seen: [who] in the event's guest identity, null when unknown. */
    data class Sighting(val who: String?, val zone: ZoneId, val reporter: String) : TeamMessage

    /** A team member closed a guest alert. */
    data class AlertResolved(val alertId: MessageId, val by: String) : TeamMessage

    companion object {
        const val MAX_WHO_LENGTH = 40
        const val MAX_NAME_LENGTH = 20
    }
}
