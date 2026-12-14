package fairylight.sunken.dev.ui.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.team.SightingEntry
import fairylight.core.team.TeamAlert

/** A sighting with the earlier sightings of the same person, newest first. */
data class SightingRow(val entry: SightingEntry, val earlier: List<SightingEntry>)

/** What the team home shows; times in [alerts] and [sightings] are on the monotonic clock [monoNow]. */
data class TeamUi(
    val alerts: List<TeamAlert>,
    val sightings: List<SightingRow>,
    /** This member's last known zone tonight; null when not known yet. */
    val myZone: ZoneId?,
    val monoNow: Long,
    val wallNow: Long,
) {
    fun wallTimeOf(monoMillis: Long): Long = wallNow - (monoNow - monoMillis)

    companion object {
        val EMPTY = TeamUi(emptyList(), emptyList(), myZone = null, monoNow = 0, wallNow = 0)
    }
}

data class TeamActions(
    val imComing: (MessageId) -> Unit = {},
    val resolve: (MessageId) -> Unit = {},
    val report: (who: String?, zone: ZoneId) -> Unit = { _, _ -> },
    val shareCode: () -> Unit = {},
    val editProfile: () -> Unit = {},
    val setMyZone: (ZoneId) -> Unit = {},
)
