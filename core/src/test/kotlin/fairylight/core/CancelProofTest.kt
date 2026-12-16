package fairylight.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CancelProofTest {
    private val secret = CancelProof.newSecret(Random(1))

    @Test
    fun the_secret_proves_its_own_alert() {
        assertEquals(CancelProof.SECRET_BYTES, secret.size)
        assertTrue(CancelProof.proves(CancelProof.alertIdFor(secret), secret))
    }

    @Test
    fun another_secret_or_another_alert_proves_nothing() {
        val other = CancelProof.newSecret(Random(2))
        assertNotEquals(CancelProof.alertIdFor(secret), CancelProof.alertIdFor(other))
        assertFalse(CancelProof.proves(CancelProof.alertIdFor(secret), other))
        assertFalse(CancelProof.proves(MessageId(12), secret))
        assertFalse(CancelProof.proves(CancelProof.alertIdFor(secret), secret.copyOf(8)))
    }
}
