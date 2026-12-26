package fairylight.core.wire

import fairylight.core.AlertReply
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.ReplyKind
import fairylight.core.TeamPayload
import fairylight.core.PublicAlert
import fairylight.core.PublicAlertWithdrawal
import fairylight.core.WristNumber
import fairylight.core.ZoneId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EnvelopeCodecTest {
    private fun env(body: fairylight.core.Body, eventId: EventId? = EventId(77), ageMillis: Long = 12_345) =
        Envelope(MessageId(-42), eventId, PeerId(5), hops = 3, ageMillis = ageMillis, body = body)

    private val samples = listOf(
        env(GuestAlert(ZoneId(4))),
        env(GuestAlert(null), eventId = null),
        env(AlertReply(MessageId(9), ReplyKind.COMING, ByteArray(64) { it.toByte() })),
        env(WristNumber(MessageId(9), ByteArray(57) { (it * 7).toByte() })),
        env(TeamPayload(keyVersion = 3, ciphertext = ByteArray(90) { (it * 3).toByte() })),
        env(PublicAlert(atWall = 1_765_000_000_000, text = "Please leave by the main stairs ✨", signature = ByteArray(64) { 7 })),
        env(PublicAlertWithdrawal(MessageId(31), signature = ByteArray(64) { 5 })),
        env(fairylight.core.TeamHeartbeat(keyVersion = 2, ciphertext = ByteArray(70) { (it * 5).toByte() })),
        env(fairylight.core.GuestCancel(MessageId(9), ByteArray(16) { (it * 11).toByte() })),
        env(fairylight.core.BeaconSetupMessage(beaconId = -9, ciphertext = ByteArray(600) { it.toByte() })),
        env(fairylight.core.BeaconReport(shortLived = true, ciphertext = ByteArray(300) { it.toByte() })),
        env(fairylight.core.BeaconReport(shortLived = false, ciphertext = ByteArray(200) { it.toByte() })),
    )

    @Test
    fun a_cancel_secret_must_have_its_exact_length() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { EnvelopeCodec.encode(env(fairylight.core.GuestCancel(MessageId(9), ByteArray(15)))) }
        val good = EnvelopeCodec.encode(env(fairylight.core.GuestCancel(MessageId(9), ByteArray(16))))
        assertNull(EnvelopeCodec.decode(good + 0), "a longer secret")
        assertNull(EnvelopeCodec.decode(good.copyOf(good.size - 1)), "a shorter secret")
    }

    @Test
    fun team_payload_that_does_not_fit_is_refused() {
        assertNull(EnvelopeCodec.encodeOrNull(env(TeamPayload(1, ByteArray(1_000)))))
    }

    @Test
    fun round_trips_with_age_rounded_down_to_seconds() {
        samples.forEach { original ->
            val decoded = EnvelopeCodec.decode(EnvelopeCodec.encode(original))
            assertEquals(original.copy(ageMillis = 12_000), decoded)
        }
    }

    @Test
    fun huge_age_saturates() {
        val decoded = EnvelopeCodec.decode(EnvelopeCodec.encode(env(GuestAlert(null), ageMillis = Long.MAX_VALUE)))!!
        assertEquals(0xFFFF_FFFFL * 1_000, decoded.ageMillis)
    }

    @Test
    fun every_truncation_is_rejected() {
        samples.forEach { original ->
            val bytes = EnvelopeCodec.encode(original)
            for (len in 0 until bytes.size) assertNull(EnvelopeCodec.decode(bytes.copyOf(len)), "length $len")
        }
    }

    @Test
    fun trailing_bytes_unknown_version_and_unknown_type_are_rejected() {
        val bytes = EnvelopeCodec.encode(samples[0])
        assertNull(EnvelopeCodec.decode(bytes + 0))
        assertNull(EnvelopeCodec.decode(bytes.copyOf().also { it[0] = 2 }))
        val typeAt = bytes.size - 2
        assertNull(EnvelopeCodec.decode(bytes.copyOf().also { it[typeAt] = 99 }))
    }

    @Test
    fun oversized_input_is_rejected() {
        assertNull(EnvelopeCodec.decode(ByteArray(EnvelopeCodec.MAX_BYTES + 1)))
    }

    @Test
    fun random_and_mutated_input_never_throws() {
        val random = Random(7)
        repeat(20_000) {
            val base = EnvelopeCodec.encode(samples[it % samples.size])
            val bytes = if (it % 2 == 0) random.nextBytes(random.nextInt(0, 200)) else
                base.copyOf().also { b -> repeat(random.nextInt(1, 4)) { b[random.nextInt(b.size)] = random.nextInt().toByte() } }
            EnvelopeCodec.decode(bytes)
        }
    }
}
