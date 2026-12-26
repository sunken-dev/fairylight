package fairylight.core

import fairylight.core.ble.AlertAdvert
import fairylight.core.ble.PresenceAdvert
import fairylight.core.ble.eventTag
import fairylight.core.event.EntranceCode
import fairylight.core.event.EventInfo
import fairylight.core.event.GuestIdentity
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamMessage

/**
 * The values behind the golden files in resources/fixtures. Each fixture there is one of these
 * values, encoded by the app version the file is named after; tests decode the files and compare.
 * Never change a value here without making its fixtures again with the version that wrote them.
 */
object WireSamples {
    val event = EventInfo(EventId(123_456), "Kellerparty ✨", 1_765_000_000_000, 1_765_050_000_000, 3, listOf("Bar", "Garden", "Dance floor"))

    /** Every switch an organizer has away from its default (loud alarms and the interval are team code only). */
    val strictEvent = event.copy(
        identity = GuestIdentity.NAME,
        reporterPicksZone = false,
        publicAlerts = false,
        teamChat = false,
        silentAlarms = true,
        defaultAlarmSound = true,
    )

    private val verifyKey = ByteArray(44) { it.toByte() }
    private val wristKey = ByteArray(36) { (it * 3).toByte() }
    private val teamKey = ByteArray(48) { 1 }
    private val signingKey = ByteArray(64) { 2 }
    private val wristPrivateKey = ByteArray(52) { 3 }

    fun entrance(event: EventInfo) = EntranceCode(event.forGuests(), verifyKey, wristKey)

    fun team(event: EventInfo) = TeamCode(event, teamKey, signingKey, wristPrivateKey)

    private const val AT = 1_765_010_000_000
    private val eventId = event.eventId
    private val origin = PeerId(0x1122_3344)
    private fun bytes(size: Int, seed: Int) = ByteArray(size) { (it * 7 + seed).toByte() }

    /** One envelope of every kind; v0.1.0 knew all but the guest's cancel. */
    val envelopes: Map<String, Envelope> = mapOf(
        "guest-alert" to Envelope(MessageId(0x0102_0304_0506_0708), eventId, origin, hops = 2, ageMillis = 61_000, GuestAlert(ZoneId(1))),
        "guest-alert-without-zone-or-event" to Envelope(MessageId(-2), null, origin, hops = 0, ageMillis = 0, GuestAlert(null)),
        "alert-reply" to Envelope(MessageId(11), eventId, PeerId(5), hops = 1, ageMillis = 3_000, AlertReply(MessageId(0x0102_0304_0506_0708), ReplyKind.COMING, bytes(64, 1))),
        "wrist-number" to Envelope(MessageId(12), eventId, origin, hops = 0, ageMillis = 1_000, WristNumber(MessageId(0x0102_0304_0506_0708), bytes(41, 2))),
        "team-payload" to Envelope(MessageId(13), eventId, PeerId(6), hops = 4, ageMillis = 120_000, TeamPayload(2, bytes(60, 3))),
        "team-heartbeat" to Envelope(MessageId(14), eventId, PeerId(6), hops = 1, ageMillis = 5_000, TeamHeartbeat(1, bytes(50, 4))),
        "public-alert" to Envelope(MessageId(15), eventId, PeerId(5), hops = 3, ageMillis = 9_000, PublicAlert(AT, "Exit B is closed ✨", bytes(64, 5))),
        "public-alert-withdrawal" to Envelope(MessageId(16), eventId, PeerId(5), hops = 0, ageMillis = 0, PublicAlertWithdrawal(MessageId(15), bytes(64, 6))),
        "beacon-setup" to Envelope(MessageId(18), eventId, PeerId(5), hops = 1, ageMillis = 4_000, BeaconSetupMessage(0x0011_2233_4455_6677, bytes(70, 8))),
        "beacon-heartbeat" to Envelope(MessageId(19), eventId, PeerId(7), hops = 0, ageMillis = 0, BeaconReport(shortLived = true, bytes(70, 9))),
        "beacon-alert-zone" to Envelope(MessageId(20), eventId, PeerId(7), hops = 0, ageMillis = 0, BeaconReport(shortLived = false, bytes(70, 10))),
        "guest-cancel" to Envelope(MessageId(17), eventId, origin, hops = 1, ageMillis = 2_000, GuestCancel(MessageId(0x0102_0304_0506_0708), bytes(16, 7))),
    )

    /** One team message of every kind; v0.1.0 knew all but off duty and chat replies, edits, deletes, reactions and pins, and sent heartbeats without battery. */
    val teamMessages: Map<String, TeamMessage> = mapOf(
        "sighting" to TeamMessage.Sighting(MessageId(21), AT, who = "Alex", zone = ZoneId(2), reporter = "Kim", note = "Red jacket"),
        "sighting-of-someone-unknown" to TeamMessage.Sighting(MessageId(22), AT, who = null, zone = ZoneId(0), reporter = "Kim"),
        "alert-resolved" to TeamMessage.AlertResolved(MessageId(0x0102_0304_0506_0708), AT, by = "Sam"),
        "broadcast" to TeamMessage.Broadcast(MessageId(23), AT, text = "Meet at the bar ✨", from = "Kim", member = 0x0A0B_0C0D_0E0F_1011),
        "broadcast-reply" to TeamMessage.Broadcast(MessageId(26), AT, text = "On my way", from = "Sam", member = 0x1213_1415_1617_1819, replyTo = MessageId(23)),
        "broadcast-edit" to TeamMessage.BroadcastEdit(MessageId(23), AT, text = "Meet at the stage ✨", member = 0x0A0B_0C0D_0E0F_1011),
        "broadcast-delete" to TeamMessage.BroadcastDelete(MessageId(23), AT, member = 0x0A0B_0C0D_0E0F_1011),
        "broadcast-reaction" to TeamMessage.BroadcastReaction(MessageId(23), AT, member = 0x1213_1415_1617_1819, name = "Sam", emoji = "👍"),
        "broadcast-reaction-taken-back" to TeamMessage.BroadcastReaction(MessageId(23), AT, member = 0x1213_1415_1617_1819, name = "Sam", emoji = null),
        "broadcast-pin" to TeamMessage.BroadcastPin(MessageId(23), AT, member = 0x1213_1415_1617_1819, name = "Sam", pinned = true),
        "broadcast-unpin" to TeamMessage.BroadcastPin(MessageId(23), AT, member = 0x1213_1415_1617_1819, name = "Sam", pinned = false),
        "status" to TeamMessage.Status(0x0A0B_0C0D_0E0F_1011, AT, name = "Kim", busy = true, pronouns = "she/her"),
        "status-left" to TeamMessage.Status(0x0A0B_0C0D_0E0F_1011, AT, name = "Kim", busy = false, left = true),
        "status-off-duty" to TeamMessage.Status(0x0A0B_0C0D_0E0F_1011, AT, name = "Kim", busy = false, offDuty = true),
        "missing" to TeamMessage.Missing(MessageId(24), AT, who = "Robin", note = "Blue cap, about 1.70 m", by = "Sam"),
        "found" to TeamMessage.Found(MessageId(24), AT, by = "Kim"),
        "alert-zone" to TeamMessage.AlertZone(MessageId(0x0102_0304_0506_0708), AT, ZoneId(2)),
        "team-call" to TeamMessage.TeamCall(MessageId(25), AT, from = "Sam", zone = ZoneId(1), member = 0x1213_1415_1617_1819),
        "coming" to TeamMessage.Coming(MessageId(25), AT, by = "Kim"),
        "neighbors" to TeamMessage.Neighbors(
            0x0A0B_0C0D_0E0F_1011, AT, peer = 0x1122_3344, role = TeamMessage.DeviceRole.ANCHOR, zone = ZoneId(1), name = "Kim",
            othersInRange = 17, heard = listOf(TeamMessage.Heard(5, -60), TeamMessage.Heard(6, -91)), battery = 80, charging = true,
        ),
        "neighbors-without-battery" to TeamMessage.Neighbors(
            0x0A0B_0C0D_0E0F_1011, AT, peer = 0x1122_3344, role = TeamMessage.DeviceRole.TEAM, zone = null, name = null,
            othersInRange = 3, heard = listOf(TeamMessage.Heard(5, -60)),
        ),
    )

    val adverts: Map<String, Any> = mapOf(
        "presence" to PresenceAdvert(origin, eventTag(eventId), digest = 0x5566_7788, ownAlertOpen = false),
        "presence-of-a-beacon-with-an-open-call" to PresenceAdvert(origin, eventTag(eventId), digest = -1, ownAlertOpen = true, anchorZone = ZoneId(3)),
        "alert" to AlertAdvert(MessageId(0x0102_0304_0506_0708), ZoneId(1), hops = 3, eventTag = eventTag(eventId)),
        "alert-without-zone" to AlertAdvert(MessageId(-2), null, hops = 0, eventTag = eventTag(eventId)),
    )

    /** What a sync request names and a response carries. */
    val syncIds = listOf(MessageId(0x0102_0304_0506_0708), MessageId(11), MessageId(-2), MessageId(Long.MAX_VALUE))
    const val SYNC_SALT = 0x1234_5678
}
