package fairylight.sunken.dev.ui.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PersonKeyTest {
    @Test
    fun a_number_decides_over_a_name() {
        assertEquals(personKey("17"), personKey("Alex 17"))
        assertEquals(personKey("17"), personKey(" 17 "))
        assertNotEquals(personKey("17"), personKey("171"))
    }

    @Test
    fun names_match_regardless_of_case_and_spaces() {
        assertEquals(personKey("Alex  B."), personKey("alex b."))
        assertNotEquals(personKey("Alex"), personKey("Robin"))
        assertEquals(null, personKey(null))
    }
}
