package fairylight.sunken.dev.team

import fairylight.core.ZoneId
import fairylight.core.team.TeamMessage

/** How a team member appears to the rest of the team tonight, and where they usually are. */
data class TeamProfile(val name: String, val zone: ZoneId) {
    companion object {
        fun validName(name: String): Boolean = name.trim().length in 1..TeamMessage.MAX_NAME_LENGTH
    }
}
