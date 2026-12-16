package fairylight.sunken.dev.nfc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class Type4TagTest {
    private fun hex(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private val ok = hex("9000")
    private val notFound = hex("6A82")
    private val selectApp = hex("00A4040007D276000085010100")
    private val selectCc = hex("00A4000C02E103")
    private val selectNdef = hex("00A4000C02E104")
    private fun read(offset: Int, length: Int) = byteArrayOf(0, 0xB0.toByte(), (offset shr 8).toByte(), offset.toByte(), length.toByte())

    @Test
    fun a_link_is_a_uri_record_with_the_https_prefix_code() {
        val message = Ndef.invite("https://fairylight.sunken.dev/e#abc")
        // Short record, first and last, well-known type "U"; payload = 0x04 (https://) + the rest.
        val rest = "fairylight.sunken.dev/e#abc".encodeToByteArray()
        assertArrayEquals(byteArrayOf(0xD1.toByte(), 1, (rest.size + 1).toByte(), 'U'.code.toByte(), 4) + rest, message)
    }

    @Test
    fun a_team_code_is_a_mime_record_so_no_browser_opens_it() {
        val message = Ndef.invite("FLT1:xyz")
        val type = Ndef.TEAM_CODE_MIME_TYPE.encodeToByteArray()
        assertArrayEquals(byteArrayOf(0xD2.toByte(), type.size.toByte(), 8) + type + "FLT1:xyz".encodeToByteArray(), message)
    }

    @Test
    fun long_payloads_use_the_four_byte_length() {
        val code = "FLT1:" + "a".repeat(300)
        val message = Ndef.invite(code)
        assertEquals(0xC2.toByte(), message[0])
        assertEquals(305, ((message[2].toInt() and 0xFF) shl 24) or ((message[3].toInt() and 0xFF) shl 16) or ((message[4].toInt() and 0xFF) shl 8) or (message[5].toInt() and 0xFF))
    }

    @Test
    fun a_reader_finds_the_message_like_on_any_type_4_tag() {
        val message = Ndef.invite("https://fairylight.sunken.dev/e#abc")
        val tag = Type4Tag { message }
        assertArrayEquals(ok, tag.respond(selectApp))
        assertArrayEquals(ok, tag.respond(selectCc))
        val cc = tag.respond(read(0, 15))
        assertEquals("capability container + OK", 17, cc.size)
        assertArrayEquals(hex("E104"), cc.copyOfRange(9, 11))
        assertArrayEquals(ok, tag.respond(selectNdef))
        val length = tag.respond(read(0, 2))
        assertEquals(message.size, ((length[0].toInt() and 0xFF) shl 8) or (length[1].toInt() and 0xFF))
        // Read in small chunks, as readers do.
        val body = (0 until message.size step 10).flatMap { offset ->
            tag.respond(read(2 + offset, minOf(10, message.size - offset))).dropLast(2)
        }.toByteArray()
        assertArrayEquals(message, body)
    }

    @Test
    fun nothing_is_offered_while_no_code_is_on_screen() {
        val tag = Type4Tag { null }
        assertArrayEquals(notFound, tag.respond(selectApp))
        assertArrayEquals(notFound, tag.respond(selectNdef))
    }

    @Test
    fun files_need_the_ndef_application_selected_first() {
        val tag = Type4Tag { Ndef.invite("FLT1:x") }
        assertArrayEquals(notFound, tag.respond(selectNdef))
        tag.respond(selectApp)
        tag.reset()
        assertArrayEquals(notFound, tag.respond(selectNdef))
    }
}
