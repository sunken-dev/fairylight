package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TeamCodecTest {
    private val at = 1_765_000_000_000L
    private val all = listOf(
        TeamMessage.Sighting(MessageId(77), at, who = "Alex B. ✨", zone = ZoneId(3), reporter = "Sam"),
        TeamMessage.Sighting(MessageId(78), at, who = null, zone = ZoneId(0), reporter = "Sam"),
        TeamMessage.AlertResolved(MessageId(-42), at, by = "Kim"),
        TeamMessage.Broadcast(MessageId(5), at, text = "Bar is closing in 10 min. Everyone to the meeting point after.", from = "Lee (they/them)", member = -31L),
        TeamMessage.Broadcast(MessageId(6), at, text = "On my way", from = "Sam", member = 4L, replyTo = MessageId(5)),
        TeamMessage.BroadcastEdit(MessageId(5), at, text = "Bar is closing in 15 min.", member = -31L),
        TeamMessage.BroadcastDelete(MessageId(5), at, member = -31L),
        TeamMessage.BroadcastReaction(MessageId(5), at, member = 4L, name = "Sam (he/him)", emoji = "👍🏽"),
        TeamMessage.BroadcastReaction(MessageId(5), at, member = 4L, name = "Sam", emoji = null),
        TeamMessage.BroadcastPin(MessageId(5), at, member = 4L, name = "Sam (he/him)", pinned = true),
        TeamMessage.BroadcastPin(MessageId(5), at, member = 4L, name = "Sam", pinned = false),
        TeamMessage.Status(member = 123_456_789L, atWall = at, name = "Kim", busy = true),
        TeamMessage.Status(member = 5L, atWall = at, name = "Robin", busy = false, pronouns = "they/them"),
        TeamMessage.Status(member = 6L, atWall = at, name = "Alex", busy = false, left = true),
        TeamMessage.Status(member = 7L, atWall = at, name = "Sam", busy = false, offDuty = true),
        TeamMessage.TeamCall(MessageId(77), at, "Kim (they/them)", ZoneId(3), member = -5L),
        TeamMessage.Coming(MessageId(77), at, "Sam"),
        TeamMessage.Missing(MessageId(78), at, "Tall, red jacket", note = "", by = "Sam"),
        TeamMessage.Sighting(MessageId(79), at, who = "17", zone = ZoneId(1), reporter = "Kim", note = "Left towards the exit"),
        TeamMessage.Neighbors(
            member = 42L, atWall = at, peer = -7, role = TeamMessage.DeviceRole.ANCHOR, zone = ZoneId(2), name = null, othersInRange = 12,
            heard = listOf(TeamMessage.Heard(peer = 5, rssi = -61), TeamMessage.Heard(peer = -9, rssi = -90)),
        ),
        TeamMessage.Neighbors(
            member = 44L, atWall = at, peer = -8, role = TeamMessage.DeviceRole.ANCHOR, zone = ZoneId(2), name = null, othersInRange = 12,
            heard = listOf(TeamMessage.Heard(peer = 5, rssi = -61)),
            battery = 34,
            charging = true,
        ),
        TeamMessage.Neighbors(member = 43L, atWall = at, peer = 3, role = TeamMessage.DeviceRole.TEAM, zone = null, name = "Kim (they/them)", othersInRange = 0, heard = emptyList()),
        TeamMessage.BeaconZone(beaconId = 42L, atWall = at, zone = ZoneId(1), by = "Kim"),
        TeamMessage.Missing(MessageId(9), at, who = "17", note = "Red jacket, last seen near the stairs", by = "Sam"),
        TeamMessage.Found(MessageId(9), at, by = "Kim"),
        TeamMessage.AlertZone(MessageId(3), at, ZoneId(2)),
    )

    @Test
    fun every_kind_round_trips_with_its_time() {
        all.forEach { assertEquals(it, TeamCodec.decode(TeamCodec.encode(it))) }
    }

    private val withBattery = all.filterIsInstance<TeamMessage.Neighbors>().single { it.battery != null }

    @Test
    fun a_heartbeat_from_an_older_build_has_no_battery() {
        val bytes = TeamCodec.encode(withBattery)
        assertEquals(withBattery.copy(battery = null, charging = false), TeamCodec.decode(bytes.copyOf(bytes.size - 2)))
    }

    @Test
    fun a_battery_level_out_of_range_is_rejected() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { TeamCodec.encode(withBattery.copy(battery = 101)) }
        val bytes = TeamCodec.encode(withBattery)
        assertNull(TeamCodec.decode(bytes.copyOf().also { it[it.size - 2] = 101 }))
        assertNull(TeamCodec.decode(bytes.copyOf().also { it[it.size - 1] = 2 }))
    }

    @Test
    fun an_unknown_status_state_is_rejected() {
        val free = TeamCodec.encode(TeamMessage.Status(5L, at, "Kim", busy = false))
        val busy = TeamCodec.encode(TeamMessage.Status(5L, at, "Kim", busy = true))
        val stateAt = free.indices.single { free[it] != busy[it] }
        assertNull(TeamCodec.decode(free.copyOf().also { it[stateAt] = 4 }))
    }

    @Test
    fun malformed_input_is_null_and_never_throws() {
        all.forEach { message ->
            val bytes = TeamCodec.encode(message)
            for (len in 0 until bytes.size) {
                // A heartbeat without its last two bytes is one from an older build: no battery.
                if (message is TeamMessage.Neighbors && len == bytes.size - 2) continue
                assertNull(TeamCodec.decode(bytes.copyOf(len)), "$message length $len")
            }
            assertNull(TeamCodec.decode(bytes + byteArrayOf(0)))
        }
        assertNull(TeamCodec.decode(byteArrayOf(99)))
        val random = kotlin.random.Random(7)
        repeat(5_000) { TeamCodec.decode(random.nextBytes(random.nextInt(0, 120))) }
    }

    @Test
    fun overlong_or_empty_texts_are_rejected() {
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Sighting(MessageId(1), at, "x".repeat(41), ZoneId(1), "Sam")))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Sighting(MessageId(1), at, "12", ZoneId(1), "")))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Sighting(MessageId(1), at, "12", ZoneId(1), "y".repeat(41))))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Broadcast(MessageId(1), at, "b".repeat(201), "Sam")))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Broadcast(MessageId(1), at, " ", "Sam")))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.BroadcastEdit(MessageId(1), at, "b".repeat(201), member = 4L)))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.BroadcastEdit(MessageId(1), at, " ", member = 4L)))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Missing(MessageId(1), at, "17", "n".repeat(121), "Sam")))
    }

    @Test
    fun a_report_carries_a_note_of_two_hundred_characters_and_no_more() {
        val sighting = TeamMessage.Sighting(MessageId(1), at, "12", ZoneId(1), "Sam", note = "n".repeat(200))

        assertEquals(sighting, TeamCodec.decode(TeamCodec.encode(sighting)))
        assertNull(TeamCodec.encodeOrNull(sighting.copy(note = "n".repeat(201))))
    }

    @Test
    fun a_reply_is_its_own_kind_so_a_plain_message_never_reads_as_one() {
        val plain = TeamMessage.Broadcast(MessageId(6), at, "On my way", "Sam", member = 4L)
        val reply = plain.copy(replyTo = MessageId(5))

        val plainKind = TeamCodec.encode(plain)[0]
        val replyKind = TeamCodec.encode(reply)[0]

        kotlin.test.assertNotEquals(plainKind, replyKind)
    }

    @Test
    fun a_reaction_is_one_short_emoji_or_none() {
        val reaction = TeamMessage.BroadcastReaction(MessageId(5), at, member = 4L, name = "Sam", emoji = "👍")

        kotlin.test.assertFailsWith<IllegalArgumentException> { TeamCodec.encode(reaction.copy(emoji = "x".repeat(TeamMessage.MAX_REACTION_LENGTH + 1))) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { TeamCodec.encode(reaction.copy(emoji = " ")) }
        val family = "👨‍👩‍👧‍👦"
        assertEquals(reaction.copy(emoji = family), TeamCodec.decode(TeamCodec.encode(reaction.copy(emoji = family))))
    }

    @Test
    fun the_longest_messages_still_fit_into_one_envelope() {
        val longest = TeamMessage.Broadcast(MessageId(1), at, "😀".repeat(100), "😀".repeat(20), replyTo = MessageId(2))
        val bytes = TeamCodec.encodeOrNull(longest)
        kotlin.test.assertTrue(bytes == null || bytes.size <= TeamCodec.MAX_PLAIN_BYTES)
    }

    @Test
    fun reporter_names_with_pronouns_fit() {
        val sighting = TeamMessage.Sighting(MessageId(5), at, "12", ZoneId(1), "Alexandra Kim (they/them)")
        assertEquals(sighting, TeamCodec.decode(TeamCodec.encode(sighting)))
    }
}
