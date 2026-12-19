package fairylight.core.aware

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AwareFramesTest {
    private fun frames(payload: ByteArray, max: Int = 255) =
        AwareFrames.split(FrameKind.PUSH, 0xABCD, payload, max).map { AwareFrames.parse(it)!! }

    @Test
    fun split_and_parse_round_trip_a_payload_across_frames() {
        val payload = Random(7).nextBytes(600)
        val raw = AwareFrames.split(FrameKind.RESPONSE, 0x1234, payload, 255)
        assertEquals(3, raw.size)
        assertTrue(raw.all { it.size <= 255 })
        val parsed = raw.map { AwareFrames.parse(it)!! }
        assertEquals(listOf(0, 1, 2), parsed.map { it.seq })
        assertEquals(listOf(false, false, true), parsed.map { it.last })
        assertTrue(parsed.all { it.kind == FrameKind.RESPONSE && it.transfer == 0x1234 })
        assertContentEquals(payload, parsed.flatMap { it.data.toList() }.toByteArray())
    }

    @Test
    fun an_empty_payload_is_one_last_frame() {
        val parsed = frames(ByteArray(0))
        assertEquals(1, parsed.size)
        assertEquals(0, parsed[0].seq)
        assertTrue(parsed[0].last)
        assertEquals(0, parsed[0].data.size)
    }

    @Test
    fun parse_ignores_an_unknown_first_byte_and_a_short_message() {
        assertNull(AwareFrames.parse(byteArrayOf(0x51, 0, 0, 0, 1, 9)))
        assertNull(AwareFrames.parse(byteArrayOf(0xA2.toByte(), 0, 0, 0)))
        assertNull(AwareFrames.parse(byteArrayOf(0xA9.toByte(), 0, 0, 0, 1)))
    }

    @Test
    fun assembly_completes_with_frames_out_of_order_and_duplicated() {
        val payload = Random(3).nextBytes(600)
        val f = frames(payload)
        val assembly = FrameAssembly(maxBytes = 4_096)
        assertNull(assembly.add(f[2]))
        assertNull(assembly.add(f[0]))
        assertNull(assembly.add(f[0]))
        assertContentEquals(payload, assembly.add(f[1]))
    }

    @Test
    fun assembly_drops_a_payload_over_its_cap() {
        val f = frames(Random(5).nextBytes(600))
        val assembly = FrameAssembly(maxBytes = 400)
        assertNull(assembly.add(f[0]))
        assertNull(assembly.add(f[1]))
        assertNull(assembly.add(f[2]))
        assertNull(assembly.add(f[0]))
        assertNull(assembly.add(f[1]))
        assertNull(assembly.add(f[2]))
    }

    @Test
    fun assembly_accepts_a_payload_exactly_at_its_cap() {
        val payload = Random(6).nextBytes(400)
        val assembly = FrameAssembly(maxBytes = 400)
        val results = frames(payload).map { assembly.add(it) }
        assertContentEquals(payload, results.last())
        assertNotNull(results.last())
    }

    @Test
    fun split_takes_only_transfer_ids_of_16_bits() {
        assertFailsWith<IllegalArgumentException> { AwareFrames.split(FrameKind.PUSH, -1, ByteArray(1), 255) }
        assertFailsWith<IllegalArgumentException> { AwareFrames.split(FrameKind.PUSH, 0x10000, ByteArray(1), 255) }
        assertEquals(0xFFFF, AwareFrames.parse(AwareFrames.split(FrameKind.PUSH, 0xFFFF, ByteArray(1), 255).single())!!.transfer)
    }

    @Test
    fun assembly_drops_a_transfer_with_a_second_last_frame() {
        val f = frames(Random(8).nextBytes(600))
        val assembly = FrameAssembly(maxBytes = 4_096)
        assertNull(assembly.add(f[2]))
        assertNull(assembly.add(Frame(FrameKind.PUSH, f[1].transfer, seq = 1, last = true, data = f[1].data)))
        assertNull(assembly.add(f[0]))
        assertNull(assembly.add(f[1]))
    }

    @Test
    fun assembly_drops_a_transfer_with_a_frame_past_its_last() {
        val f = frames(Random(9).nextBytes(600))
        val past = Frame(FrameKind.PUSH, f[0].transfer, seq = 3, last = false, data = byteArrayOf(1))

        val pastAfterLast = FrameAssembly(maxBytes = 4_096)
        assertNull(pastAfterLast.add(f[2]))
        assertNull(pastAfterLast.add(past))
        assertNull(pastAfterLast.add(f[0]))
        assertNull(pastAfterLast.add(f[1]))

        val pastBeforeLast = FrameAssembly(maxBytes = 4_096)
        assertNull(pastBeforeLast.add(past))
        assertNull(pastBeforeLast.add(f[0]))
        assertNull(pastBeforeLast.add(f[1]))
        assertNull(pastBeforeLast.add(f[2]))
    }

    @Test
    fun split_rejects_more_than_256_frames() {
        assertFailsWith<IllegalArgumentException> {
            AwareFrames.split(FrameKind.PUSH, 1, ByteArray(257 * 10), 15)
        }
        assertEquals(256, AwareFrames.split(FrameKind.PUSH, 1, ByteArray(256 * 10), 15).size)
    }
}
