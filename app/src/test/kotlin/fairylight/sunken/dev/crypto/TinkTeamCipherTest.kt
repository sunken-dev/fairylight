package fairylight.sunken.dev.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TinkTeamCipherTest {
    private val team = EventKeys.newEvent(eventInfo())
    private val cipher = TinkTeamCipher(team)
    private val plain = "sighting".encodeToByteArray()

    @Test
    fun round_trip() {
        assertArrayEquals(plain, cipher.open(cipher.seal(plain)))
    }

    @Test
    fun other_events_and_versions_cannot_read_it() {
        val sealed = cipher.seal(plain)
        assertNull(TinkTeamCipher(EventKeys.newEvent(eventInfo(id = 8))).open(sealed))
        assertNull(TinkTeamCipher(EventKeys.nextTeamVersion(team)).open(sealed))
    }

    @Test
    fun tampered_or_garbage_bytes_are_refused() {
        val sealed = cipher.seal(plain).also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertNull(cipher.open(sealed))
        assertNull(cipher.open(ByteArray(3)))
    }
}
