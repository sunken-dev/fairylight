package fairylight.core.event

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuestIdentityTest {
    @Test
    fun organizers_can_allow_names_numbers_or_both() {
        assertEquals(GuestIdentity.NAME, GuestIdentity.of(name = true, number = false))
        assertEquals(GuestIdentity.WRIST_NUMBER, GuestIdentity.of(name = false, number = true))
        assertEquals(GuestIdentity.NAME_OR_NUMBER, GuestIdentity.of(name = true, number = true))
        assertNull(GuestIdentity.of(name = false, number = false))
    }

    @Test
    fun name_or_number_takes_free_text_like_a_name() {
        assertEquals("Kim 17", GuestIdentity.NAME_OR_NUMBER.limit("  Kim\n 17 "))
        assertEquals("17", GuestIdentity.NAME_OR_NUMBER.limit("17"))
        assertEquals(true, GuestIdentity.NAME_OR_NUMBER.allowsName)
        assertEquals(true, GuestIdentity.NAME_OR_NUMBER.allowsNumber)
        assertEquals(false, GuestIdentity.NAME.allowsNumber)
    }

    @Test
    fun a_text_is_cut_to_its_length_and_its_bytes_without_splitting_a_character() {
        assertEquals("abc", fitText("abc", 5))
        assertEquals("ab ", fitText("ab cd", 3))
        assertEquals("a", fitText("a😀", 2))
        assertEquals("üü", fitText("üüü", 3, maxBytes = 5))
        assertEquals("😀", fitText("😀😀", 4, maxBytes = 7))
    }
}
