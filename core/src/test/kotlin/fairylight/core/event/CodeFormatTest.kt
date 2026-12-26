package fairylight.core.event

import fairylight.core.EventId
import fairylight.core.ZoneId
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CodeFormatTest {
    private val info = EventInfo(
        eventId = EventId(123456),
        name = "Kellerparty ✨ Ünïcode",
        createdAtMillis = 1_765_000_000_000,
        expiresAtMillis = 1_765_050_000_000,
        version = 3,
        zones = (1..32).map { "Zone $it" },
    )
    private val guestInfo = info.forGuests()
    private val entrance = EntranceCode(guestInfo, verifyKey = ByteArray(40) { it.toByte() }, wristKey = ByteArray(50) { (it * 3).toByte() })
    private val team = TeamCode(info, teamKey = ByteArray(60) { 1 }, signingKey = ByteArray(70) { 2 }, wristPrivateKey = ByteArray(80) { 3 })

    @Test
    fun entrance_round_trip() {
        val text = CodeFormat.encodeEntrance(entrance)
        assertTrue(text.startsWith("https://${CodeFormat.ENTRANCE_HOST}/e#"))
        assertEquals(DecodedCode.Entrance(entrance), CodeFormat.decode(text))
    }

    @Test
    fun team_round_trip() {
        val text = CodeFormat.encodeTeam(team)
        assertTrue(text.startsWith("FLT1:"))
        assertEquals(DecodedCode.Team(team), CodeFormat.decode(text))
    }

    @Test
    fun public_alerts_switch_round_trips() {
        listOf(true, false).forEach { allowed ->
            val code = EntranceCode(guestInfo.copy(publicAlerts = allowed), entrance.verifyKey, entrance.wristKey)
            assertEquals(DecodedCode.Entrance(code), CodeFormat.decode(CodeFormat.encodeEntrance(code)))
        }
    }

    @Test
    fun team_chat_switch_round_trips_and_is_on_unless_switched_off() {
        assertTrue(info.teamChat)
        listOf(true, false).forEach { chat ->
            val code = EntranceCode(guestInfo.copy(teamChat = chat), entrance.verifyKey, entrance.wristKey)
            assertEquals(DecodedCode.Entrance(code), CodeFormat.decode(CodeFormat.encodeEntrance(code)))
        }
    }

    @Test
    fun alarm_rules_round_trip_and_are_off_unless_set() {
        assertEquals(false, info.silentAlarms)
        assertEquals(false, info.defaultAlarmSound)
        listOf(info.copy(silentAlarms = true), info.copy(defaultAlarmSound = true)).forEach { event ->
            val code = EntranceCode(event.forGuests(), entrance.verifyKey, entrance.wristKey)
            assertEquals(DecodedCode.Entrance(code), CodeFormat.decode(CodeFormat.encodeEntrance(code)))
        }
    }

    @Test
    fun loud_alarms_round_trip_in_team_codes_and_stay_out_of_entrance_codes() {
        assertEquals(false, info.loudAlarms)
        val loud = TeamCode(info.copy(loudAlarms = true), team.teamKey, team.signingKey, team.wristPrivateKey)
        assertEquals(DecodedCode.Team(loud), CodeFormat.decode(CodeFormat.encodeTeam(loud)))
        // Guests do not ring: entrance codes never carry the flag.
        val guest = EntranceCode(guestInfo.copy(loudAlarms = true), entrance.verifyKey, entrance.wristKey)
        assertEquals(DecodedCode.Entrance(EntranceCode(guestInfo, entrance.verifyKey, entrance.wristKey)), CodeFormat.decode(CodeFormat.encodeEntrance(guest)))
    }

    @Test
    fun loud_team_codes_use_a_new_format_so_older_apps_ask_for_an_update() {
        fun formatOf(text: String) = java.util.Base64.getUrlDecoder().decode(text.substringAfter("FLT1:"))[0].toInt()
        val loud = TeamCode(info.copy(loudAlarms = true), team.teamKey, team.signingKey, team.wristPrivateKey)
        assertEquals(5L, formatOf(CodeFormat.encodeTeam(loud)).toLong())
        // Unchanged without loud alarms.
        assertEquals(3L, formatOf(CodeFormat.encodeTeam(team)).toLong())
    }

    private fun teamWith(minutes: Int) = TeamCode(info.copy(heartbeatMinutes = minutes), team.teamKey, team.signingKey, team.wristPrivateKey)

    @Test
    fun the_heartbeat_interval_round_trips_in_team_codes_from_one_to_ten_minutes() {
        assertEquals(5, info.heartbeatMinutes)
        (1..10).forEach { minutes ->
            val code = teamWith(minutes)
            assertEquals(DecodedCode.Team(code), CodeFormat.decode(CodeFormat.encodeTeam(code)))
        }
    }

    @Test
    fun the_default_interval_keeps_the_format_older_builds_read() {
        val usual = payload(CodeFormat.encodeTeam(team))
        val other = payload(CodeFormat.encodeTeam(teamWith(6)))
        assertEquals(3, usual[0].toInt())
        assertEquals(4, other[0].toInt())
        assertEquals(usual.size + 1, other.size)
    }

    @Test
    fun guest_codes_never_carry_the_interval() {
        val guest = EntranceCode(guestInfo.copy(heartbeatMinutes = 2), entrance.verifyKey, entrance.wristKey)
        val text = CodeFormat.encodeEntrance(guest)
        assertEquals(CodeFormat.encodeEntrance(entrance), text)
        assertEquals(5, (CodeFormat.decode(text) as DecodedCode.Entrance).code.event.heartbeatMinutes)
    }

    @Test
    fun an_interval_outside_one_to_ten_minutes_is_malformed() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { CodeFormat.encodeTeam(teamWith(0)) }
        val usual = payload(CodeFormat.encodeTeam(team))
        val other = payload(CodeFormat.encodeTeam(teamWith(6)))
        val at = (1 until usual.size).first { usual[it] != other[it] }
        listOf(0, 11).forEach { bad ->
            val broken = other.copyOf().also { it[at] = bad.toByte() }
            assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode("FLT1:" + b64(broken)))
        }
    }

    @Test
    fun the_help_point_round_trips_in_entrance_and_team_codes_and_is_none_unless_set() {
        assertEquals(null, info.helpPoint)
        listOf(ZoneId(0), ZoneId(31)).forEach { zone ->
            val event = info.copy(helpPoint = zone)
            val guest = EntranceCode(event.forGuests(), entrance.verifyKey, entrance.wristKey)
            val staff = TeamCode(event, team.teamKey, team.signingKey, team.wristPrivateKey)
            assertEquals(DecodedCode.Entrance(guest), CodeFormat.decode(CodeFormat.encodeEntrance(guest)))
            assertEquals(DecodedCode.Team(staff), CodeFormat.decode(CodeFormat.encodeTeam(staff)))
        }
    }

    @Test
    fun team_codes_with_a_help_point_use_a_new_format_so_older_apps_ask_for_an_update() {
        val event = info.copy(helpPoint = ZoneId(1))
        val staff = payload(CodeFormat.encodeTeam(TeamCode(event, team.teamKey, team.signingKey, team.wristPrivateKey)))
        assertEquals(6, staff[0].toInt())
        assertEquals(3, payload(CodeFormat.encodeTeam(team))[0].toInt())
    }

    @Test
    fun a_help_point_keeps_the_interval_and_loud_alarms_in_team_codes_and_out_of_guest_codes() {
        val event = info.copy(helpPoint = ZoneId(1), heartbeatMinutes = 2, loudAlarms = true)
        val staff = TeamCode(event, team.teamKey, team.signingKey, team.wristPrivateKey)
        val guest = CodeFormat.decode(CodeFormat.encodeEntrance(EntranceCode(event.forGuests(), entrance.verifyKey, entrance.wristKey)))
        assertEquals(DecodedCode.Team(staff), CodeFormat.decode(CodeFormat.encodeTeam(staff)))
        assertEquals(guestInfo.copy(helpPoint = ZoneId(1)), (guest as DecodedCode.Entrance).code.event)
    }

    private fun teamWithout(event: EventInfo) = TeamCode(event.copy(missingPersons = false), team.teamKey, team.signingKey, team.wristPrivateKey)

    @Test
    fun missing_persons_are_on_unless_switched_off_and_round_trip_in_team_codes() {
        assertTrue(info.missingPersons)
        listOf(info, info.copy(helpPoint = ZoneId(1)), info.copy(loudAlarms = true, heartbeatMinutes = 7), info.copy(helpPoint = ZoneId(0), loudAlarms = true)).forEach { event ->
            val code = teamWithout(event)
            assertEquals(DecodedCode.Team(code), CodeFormat.decode(CodeFormat.encodeTeam(code)))
        }
    }

    @Test
    fun team_codes_without_missing_persons_use_a_new_format_so_older_apps_ask_for_an_update() {
        listOf(info, info.copy(helpPoint = ZoneId(1)), info.copy(loudAlarms = true), info.copy(heartbeatMinutes = 2)).forEach { event ->
            assertEquals(7, payload(CodeFormat.encodeTeam(teamWithout(event)))[0].toInt())
        }
        // With missing persons on, nothing changes.
        assertEquals(3, payload(CodeFormat.encodeTeam(team))[0].toInt())
    }

    @Test
    fun guest_codes_never_carry_the_missing_persons_switch() {
        val guest = EntranceCode(guestInfo.copy(missingPersons = false), entrance.verifyKey, entrance.wristKey)
        val text = CodeFormat.encodeEntrance(guest)
        assertEquals(CodeFormat.encodeEntrance(entrance), text)
        assertTrue((CodeFormat.decode(text) as DecodedCode.Entrance).code.event.missingPersons)
    }

    @Test
    fun a_help_point_that_is_no_zone_cannot_be_encoded_or_decoded() {
        val few = info.copy(zones = listOf("Bar", "Garden"))
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            CodeFormat.encodeEntrance(EntranceCode(few.copy(helpPoint = ZoneId(2)), entrance.verifyKey, entrance.wristKey))
        }
        fun bytesWith(zone: Int) = payload(CodeFormat.encodeEntrance(EntranceCode(few.copy(helpPoint = ZoneId(zone)), entrance.verifyKey, entrance.wristKey)))
        val bytes = bytesWith(1)
        val at = bytes.indices.first { bytes[it] != bytesWith(0)[it] }
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode(entranceText(bytes.copyOf().also { it[at] = 3 })))
    }

    @Test
    fun an_event_may_last_a_month() {
        val month = info.copy(expiresAtMillis = info.createdAtMillis + 31L * 24 * 3_600_000 + 4 * 3_600_000)
        val code = TeamCode(month, team.teamKey, team.signingKey, team.wristPrivateKey)
        assertEquals(DecodedCode.Team(code), CodeFormat.decode(CodeFormat.encodeTeam(code)))
    }

    @Test
    fun codes_of_earlier_events_with_more_and_longer_zones_still_read() {
        val earlier = EntranceCode(guestInfo.copy(zones = (1..32).map { "Zone number ".padEnd(24, 'x') + "" }.mapIndexed { i, z -> z.take(21) + i }), entrance.verifyKey, entrance.wristKey)
        assertEquals(DecodedCode.Entrance(earlier), CodeFormat.decode(CodeFormat.encodeEntrance(earlier)))
    }

    @Test
    fun name_or_number_round_trips() {
        val both = EntranceCode(guestInfo.copy(identity = GuestIdentity.NAME_OR_NUMBER), entrance.verifyKey, entrance.wristKey)
        assertEquals(DecodedCode.Entrance(both), CodeFormat.decode(CodeFormat.encodeEntrance(both)))
    }

    @Test
    fun guest_identity_round_trips() {
        val byName = EntranceCode(guestInfo.copy(identity = GuestIdentity.NAME), entrance.verifyKey, entrance.wristKey)
        assertEquals(DecodedCode.Entrance(byName), CodeFormat.decode(CodeFormat.encodeEntrance(byName)))
        val teamByName = TeamCode(info.copy(identity = GuestIdentity.NAME), team.teamKey, team.signingKey, team.wristPrivateKey)
        assertEquals(DecodedCode.Team(teamByName), CodeFormat.decode(CodeFormat.encodeTeam(teamByName)))
    }

    @Test
    fun reporter_zone_choice_round_trips() {
        val fixed = EntranceCode(guestInfo.copy(reporterPicksZone = false), entrance.verifyKey, entrance.wristKey)
        assertEquals(DecodedCode.Entrance(fixed), CodeFormat.decode(CodeFormat.encodeEntrance(fixed)))
    }

    @Test
    fun unknown_event_flags_are_malformed() {
        val bytes = payload(CodeFormat.encodeEntrance(entrance)).also { it[flagsIndex()] = 0xFF.toByte() }
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode(entranceText(bytes)))
    }

    @Test
    fun unknown_guest_identity_is_malformed() {
        val bytes = payload(CodeFormat.encodeEntrance(entrance)).also { it[identityIndex()] = 9 }
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode(entranceText(bytes)))
    }

    @Test
    fun guest_input_is_limited_by_identity_without_splitting_characters() {
        assertEquals("123456", GuestIdentity.WRIST_NUMBER.limit(" 12a34567 "))
        assertEquals("A".repeat(39), GuestIdentity.NAME.limit("A".repeat(39) + "😀"))
        assertEquals("Alex B.", GuestIdentity.NAME.limit("  Alex\tB.\r\n "))
        assertEquals(40, GuestIdentity.NAME.limit("x".repeat(60)).length)
    }

    private fun identityIndex(): Int = firstDifference(info, info.copy(identity = GuestIdentity.NAME))

    private fun flagsIndex(): Int = firstDifference(info, info.copy(reporterPicksZone = false))

    /** Where the entrance codes of two events that differ in one field first differ. */
    private fun firstDifference(a: EventInfo, b: EventInfo): Int {
        val first = payload(CodeFormat.encodeEntrance(EntranceCode(a, entrance.verifyKey, entrance.wristKey)))
        val second = payload(CodeFormat.encodeEntrance(EntranceCode(b, entrance.verifyKey, entrance.wristKey)))
        return first.indices.first { first[it] != second[it] }
    }

    @Test
    fun entrance_codes_use_the_app_domain_and_old_links_still_work() {
        val text = CodeFormat.encodeEntrance(entrance)
        assertTrue(text.startsWith("https://fairylight.sunken.dev/e#"))
        val legacy = text.replace("https://fairylight.sunken.dev/", "https://fairylight.example/")
        assertEquals(DecodedCode.Entrance(entrance), CodeFormat.decode(legacy))
    }

    @Test
    fun codes_are_found_inside_shared_text() {
        val link = CodeFormat.encodeEntrance(entrance)
        assertEquals(link, CodeFormat.find("Here is tonight's code:\n$link\nSee you!"))
        assertEquals(link, CodeFormat.find("$link."))
        val team = CodeFormat.encodeTeam(team)
        assertEquals(team, CodeFormat.find("team: $team"))
        assertEquals(null, CodeFormat.find("nothing here https://example.com/e#abc"))
    }

    @Test
    fun foreign_text_is_not_fairylight() {
        assertEquals(DecodedCode.Invalid(InvalidReason.NOT_FAIRYLIGHT), CodeFormat.decode("https://example.com/hello"))
        assertEquals(DecodedCode.Invalid(InvalidReason.NOT_FAIRYLIGHT), CodeFormat.decode(""))
    }

    @Test
    fun unknown_format_version_is_unsupported() {
        val bytes = payload(CodeFormat.encodeTeam(team)).also { it[0] = 10 }
        assertEquals(DecodedCode.Invalid(InvalidReason.UNSUPPORTED_VERSION), CodeFormat.decode("FLT1:" + b64(bytes)))
    }

    @Test
    fun every_truncation_is_malformed() {
        val bytes = payload(CodeFormat.encodeTeam(team))
        for (len in 1 until bytes.size) {
            val decoded = CodeFormat.decode("FLT1:" + b64(bytes.copyOf(len)))
            assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), decoded, "length $len")
        }
    }

    @Test
    fun trailing_bytes_are_malformed() {
        val bytes = payload(CodeFormat.encodeEntrance(entrance)) + byteArrayOf(0)
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode(entranceText(bytes)))
    }

    @Test
    fun oversized_length_field_is_malformed() {
        val bytes = payload(CodeFormat.encodeEntrance(entrance))
        bytes[bytes.size - 52] = 0x7F
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode(entranceText(bytes)))
    }

    @Test
    fun invalid_base64_is_malformed() {
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode("FLT1:***"))
    }

    @Test
    fun team_payload_behind_entrance_prefix_is_malformed() {
        val bytes = payload(CodeFormat.encodeTeam(team))
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode(entranceText(bytes)))
    }

    @Test
    fun too_many_zones_cannot_be_encoded_or_decoded() {
        val tooMany = info.copy(zones = (1..33).map { "Z$it" })
        kotlin.test.assertFailsWith<IllegalArgumentException> { CodeFormat.encodeTeam(TeamCode(tooMany, byteArrayOf(1), byteArrayOf(1), byteArrayOf(1))) }
    }

    @Test
    fun zone_count_above_limit_is_malformed_on_decode() {
        val bytes = payload(CodeFormat.encodeTeam(team))
        val zoneCountAt = 2 + 4 + 2 + info.name.encodeToByteArray().size + 8 + 8 + 4
        assertEquals(EventInfo.MAX_ZONES, bytes[zoneCountAt].toInt())
        bytes[zoneCountAt] = (EventInfo.MAX_ZONES + 1).toByte()
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode("FLT1:" + b64(bytes)))
    }

    @Test
    fun guest_codes_tell_neither_the_creation_time_nor_the_team_code_version() {
        val other = EntranceCode(info.copy(createdAtMillis = info.createdAtMillis - 60_000, version = 7), entrance.verifyKey, entrance.wristKey)
        val same = EntranceCode(info, entrance.verifyKey, entrance.wristKey)
        assertEquals(CodeFormat.encodeEntrance(same), CodeFormat.encodeEntrance(other))
    }

    @Test
    fun a_guest_code_with_an_impossible_expiry_is_malformed() {
        fun withExpiry(expires: Long): DecodedCode {
            val bytes = payload(CodeFormat.encodeEntrance(entrance))
            java.nio.ByteBuffer.wrap(bytes, 8 + info.name.encodeToByteArray().size, 8).putLong(expires)
            return CodeFormat.decode(entranceText(bytes))
        }
        val malformed = DecodedCode.Invalid(InvalidReason.MALFORMED)
        assertEquals(listOf(malformed, malformed, malformed), listOf(Long.MAX_VALUE, 0, -1).map(::withExpiry))
        assertIs<DecodedCode.Entrance>(withExpiry(info.expiresAtMillis + 1))
    }

    @Test
    fun the_guest_format_in_a_team_code_is_malformed() {
        val bytes = payload(CodeFormat.encodeTeam(team)).also { it[0] = 8 }
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode("FLT1:" + b64(bytes)))
    }

    @Test
    fun extreme_times_are_malformed() {
        fun withTimes(created: Long, expires: Long): DecodedCode {
            val bytes = payload(CodeFormat.encodeTeam(team))
            val at = 8 + info.name.encodeToByteArray().size
            java.nio.ByteBuffer.wrap(bytes, at, 16).putLong(created).putLong(expires)
            return CodeFormat.decode("FLT1:" + b64(bytes))
        }
        val malformed = DecodedCode.Invalid(InvalidReason.MALFORMED)
        assertEquals(malformed, withTimes(info.createdAtMillis, Long.MAX_VALUE))
        assertEquals(malformed, withTimes(-1, 1_000))
        assertEquals(malformed, withTimes(0, 33L * 24 * 3_600_000))
        assertIs<DecodedCode.Team>(withTimes(0, 32L * 24 * 3_600_000))
    }

    @Test
    fun random_and_mutated_input_never_throws() {
        val random = kotlin.random.Random(42)
        val valid = payload(CodeFormat.encodeTeam(team))
        repeat(20_000) {
            val bytes = if (it % 2 == 0) {
                random.nextBytes(random.nextInt(0, 300))
            } else {
                valid.copyOf().also { b -> repeat(random.nextInt(1, 5)) { b[random.nextInt(b.size)] = random.nextInt().toByte() } }
            }
            CodeFormat.decode("FLT1:" + b64(bytes))
            CodeFormat.decode(entranceText(bytes))
        }
    }

    @Test
    fun expiry_before_creation_is_malformed() {
        val bad = payload(CodeFormat.encodeTeam(team))
        // createdAt sits after: version(1) kind(1) eventId(4) nameLen(2) name
        val nameLen = info.name.encodeToByteArray().size
        val createdAt = 8 + nameLen
        java.nio.ByteBuffer.wrap(bad, createdAt, 8).putLong(Long.MAX_VALUE)
        assertEquals(DecodedCode.Invalid(InvalidReason.MALFORMED), CodeFormat.decode("FLT1:" + b64(bad)))
    }

    private fun payload(text: String): ByteArray = Base64.getUrlDecoder().decode(text.substringAfter('#').substringAfter("FLT1:"))
    private fun b64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun entranceText(bytes: ByteArray) = "https://${CodeFormat.ENTRANCE_HOST}/e#" + b64(bytes)

    @Test
    fun always_vibrating_round_trips_in_team_codes_of_a_format_of_its_own_and_stays_out_of_guest_codes() {
        assertEquals(false, info.alwaysVibrate)
        for (event in listOf(info, info.copy(missingPersons = false, helpPoint = ZoneId(1), heartbeatMinutes = 7, loudAlarms = true))) {
            val vibrating = TeamCode(event.copy(alwaysVibrate = true), team.teamKey, team.signingKey, team.wristPrivateKey)
            val text = CodeFormat.encodeTeam(vibrating)
            assertEquals(DecodedCode.Team(vibrating), CodeFormat.decode(text))
            assertEquals(9, payload(text)[0].toInt())
        }
        val guest = EntranceCode(guestInfo.copy(alwaysVibrate = true), entrance.verifyKey, entrance.wristKey)
        assertEquals(CodeFormat.encodeEntrance(entrance), CodeFormat.encodeEntrance(guest))
    }
}
