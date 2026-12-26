package fairylight.sunken.dev.ui.team

import fairylight.core.team.NetworkDevice
import fairylight.sunken.dev.team.BatteryLevel
import fairylight.core.MessageId
import fairylight.core.ShownPublicAlert
import fairylight.core.ZoneId
import fairylight.core.team.SightingEntry
import fairylight.core.team.TeamAlert
import fairylight.core.team.MemberStatus
import fairylight.core.team.MissingPerson
import fairylight.core.team.ChatMessage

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
    val broadcasts: List<ChatMessage> = emptyList(),
    val statuses: List<MemberStatus> = emptyList(),
    val missing: List<MissingPerson> = emptyList(),
    /** Whether this member chose busy; null before the team session runs. */
    val busy: Boolean? = null,
    /** A team phone still uses an older team code version (spec: old code banner). */
    val olderCodeSeen: Boolean = false,
    /** Public alerts showing on guest phones, newest first. */
    val publicAlerts: List<ShownPublicAlert> = emptyList(),
    /** This phone's member id, to tell its own chat messages from others'. */
    val myMember: Long? = null,
    /** The chat messages pinned for the whole team, the newest pin first. */
    val pinned: List<fairylight.core.team.PinnedMessage> = emptyList(),
    /** Battery of teammates and beacons by member id, from their newest heartbeat. */
    val batteries: Map<Long, BatteryLevel> = emptyMap(),
    /** When each member's newest heartbeat was sent, on the wall clock, by member id. */
    val heartbeats: Map<Long, Long> = emptyMap(),
    /** The message waiting for its undo window: its card shows it as pending. */
    val held: Held? = null,
    /** Alerts muted on this phone for a minute, with when each mute ends on the monotonic clock [monoNow]. */
    val muted: Map<MessageId, Long> = emptyMap(),
    /** The alert this phone rings for now (see ringPlan); null while it rings for none. */
    val ringingHere: MessageId? = null,
    /** Zone of the strongest beacon this phone hears; null while it hears none. */
    val nearZone: ZoneId? = null,
) {
    fun wallTimeOf(monoMillis: Long): Long = wallNow - (monoNow - monoMillis)

    companion object {
        val EMPTY = TeamUi(emptyList(), emptyList(), myZone = null, monoNow = 0, wallNow = 0)
    }
}

data class TeamActions(
    val imComing: (MessageId) -> Unit = {},
    val resolve: (MessageId) -> Unit = {},
    /** Stops this phone ringing for one alert for a minute. */
    val mute: (MessageId) -> Unit = {},
    val report: (who: String?, zone: ZoneId, note: String?) -> Unit = { _, _, _ -> },
    val setMyZone: (ZoneId) -> Unit = {},
    val broadcast: (String) -> Unit = {},
    /** A chat message answering the message [to]. */
    val reply: (text: String, to: MessageId) -> Unit = { _, _ -> },
    /** New text for this phone's own chat message; false when the team phones would not take it (too late). */
    val editBroadcast: suspend (MessageId, String) -> Boolean = TAKEN_EDIT,
    /** Deletes this phone's own chat message; false when the team phones would not take it (too late). */
    val deleteBroadcast: suspend (MessageId) -> Boolean = TAKEN_DELETE,
    /** Pins a chat message for the whole team, or unpins it. */
    val pin: (MessageId, Boolean) -> Unit = { _, _ -> },
    /** This phone's reaction to a chat message; null takes it back. */
    val react: (MessageId, String?) -> Unit = { _, _ -> },
    val reportMissing: (who: String, note: String) -> Unit = { _, _ -> },
    val markFound: (MessageId) -> Unit = {},
    val sendPublicAlert: (String) -> Unit = {},
    val withdrawPublicAlert: (MessageId) -> Unit = {},
    /** Opens the Find screen for a call; null where there is none, as in the team tour, and no Find button shows. */
    val find: ((TeamAlert) -> Unit)? = null,
    val callTeam: (ZoneId) -> Unit = {},
    /** Keeps a held-back message (resolved, found) from going out. */
    val undo: () -> Unit = {},
)

// One instance each, so TeamActions() equals TeamActions() (a suspend lambda is a new object each time).
private val TAKEN_EDIT: suspend (MessageId, String) -> Boolean = { _, _ -> true }
private val TAKEN_DELETE: suspend (MessageId) -> Boolean = { true }

/** When the newest heartbeat of each device was sent, by member id. */
fun heartbeatsOf(devices: List<NetworkDevice>): Map<Long, Long> = devices.associate { it.member to it.atWall }

/** The batteries the newest heartbeats report, by member id; devices without one are left out. */
fun batteriesOf(devices: List<NetworkDevice>): Map<Long, BatteryLevel> =
    devices.mapNotNull { device -> device.battery?.let { device.member to BatteryLevel(it, device.charging) } }.toMap()
