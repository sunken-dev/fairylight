package fairylight.sunken.dev.service

import org.junit.Assert.assertEquals
import org.junit.Test

class RedactionTest {
    @Test
    fun a_short_id_keeps_four_hex_digits() {
        assertEquals("002a", Redaction.shortId(0x2a))
        assertEquals("beef", Redaction.shortId(0xdeadbeef.toInt()))
        assertEquals("ffff", Redaction.shortId(-1))
    }

    @Test
    fun bluetooth_and_wifi_addresses_are_masked() {
        assertEquals(
            "connect to <address> failed, wifi <address> gone",
            Redaction.scrub("connect to 4C:2E:FE:01:9a:bc failed, wifi 02-00-00-aa-BB-cc gone"),
        )
    }

    @Test
    fun other_text_stays_as_it_is() {
        val line = "sync error: IOException at 12:30:45 · digest 0a1b2c3d · ids 01:02:03:04:05 · 01:02:03:04:05:06:07"
        assertEquals(line, Redaction.scrub(line))
    }
}
