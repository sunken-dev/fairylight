package fairylight.core.ble

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull

class FramingTest {
    private fun roundTrip(size: Int, chunk: Int) {
        val payload = Random(size).nextBytes(size)
        val reassembler = Framing.Reassembler(maxBytes = 10_000)
        val frames = Framing.split(payload, chunk)
        frames.dropLast(1).forEach { assertNull(reassembler.add(it)) }
        assertContentEquals(payload, reassembler.add(frames.last()))
    }

    @Test
    fun round_trips_many_sizes() {
        listOf(0, 1, 16, 17, 241, 244, 500, 5_000).forEach { size ->
            listOf(20, 244).forEach { chunk -> roundTrip(size, chunk) }
        }
    }

    @Test
    fun reassembler_is_reusable_after_a_message() {
        val r = Framing.Reassembler(10_000)
        repeat(2) {
            val frames = Framing.split(byteArrayOf(1, 2, 3), 20)
            frames.forEach { f -> r.add(f) }
        }
    }

    @Test
    fun gap_is_rejected() {
        val frames = Framing.split(ByteArray(100), 20)
        val r = Framing.Reassembler(10_000)
        r.add(frames[0])
        assertNull(r.add(frames[2]))
        assertNull(r.add(frames.last()), "after a gap the message is dropped")
    }

    @Test
    fun duplicate_is_rejected() {
        val frames = Framing.split(ByteArray(100), 20)
        val r = Framing.Reassembler(10_000)
        r.add(frames[0])
        r.add(frames[1])
        r.add(frames[1])
        frames.drop(2).forEach { assertNull(r.add(it)) }
    }

    @Test
    fun a_new_message_can_restart_mid_way() {
        val r = Framing.Reassembler(10_000)
        val abandoned = Framing.split(ByteArray(100) { 1 }, 20)
        r.add(abandoned[0])
        r.add(abandoned[1])
        val fresh = byteArrayOf(4, 5, 6)
        val frames = Framing.split(fresh, 20)
        kotlin.test.assertContentEquals(fresh, r.add(frames.single()))
    }

    @Test
    fun frame_size_never_exceeds_the_512_byte_attribute_limit() {
        kotlin.test.assertEquals(20, Framing.frameSize(23))
        kotlin.test.assertEquals(244, Framing.frameSize(247))
        kotlin.test.assertEquals(512, Framing.frameSize(517))
        kotlin.test.assertEquals(512, Framing.frameSize(9_999))
        kotlin.test.assertEquals(20, Framing.frameSize(5))
    }

    @Test
    fun oversize_is_rejected() {
        val r = Framing.Reassembler(maxBytes = 50)
        val frames = Framing.split(ByteArray(100), 20)
        frames.forEach { assertNull(r.add(it)) }
    }

    @Test
    fun garbage_frames_never_throw() {
        val random = Random(2)
        val r = Framing.Reassembler(1_000)
        repeat(10_000) { r.add(random.nextBytes(random.nextInt(0, 40))) }
    }
}
