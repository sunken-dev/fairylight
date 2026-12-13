package fairylight.sunken.dev.crypto

import fairylight.core.MessageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WristNumberCryptoTest {
    private val team = EventKeys.newEvent(eventInfo())
    private val sealer = HpkeWristSealer(EventKeys.entranceFor(team))
    private val opener = HpkeWristOpener(team)

    @Test
    fun round_trip() {
        val sealed = sealer.seal(MessageId(1), "0427")
        assertEquals("0427", opener.open(MessageId(1), sealed))
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("0427"))
    }

    @Test
    fun sealed_for_one_alert_does_not_open_as_another() {
        assertNull(opener.open(MessageId(2), sealer.seal(MessageId(1), "0427")))
    }

    @Test
    fun other_event_cannot_open() {
        val other = HpkeWristOpener(EventKeys.newEvent(eventInfo(id = 8)))
        assertNull(other.open(MessageId(1), sealer.seal(MessageId(1), "0427")))
    }

    @Test
    fun garbage_does_not_open() {
        assertNull(opener.open(MessageId(1), byteArrayOf(1, 2, 3)))
    }
}
