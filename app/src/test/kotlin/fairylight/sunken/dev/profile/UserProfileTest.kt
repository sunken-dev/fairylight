package fairylight.sunken.dev.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserProfileTest {
    @Test
    fun names_of_any_script_keep_their_letters_accents_and_marks() {
        val combiningDots = 0x308.toChar()
        for (name in listOf("Kim", "Özlem", "Jean-Luc", "O'Neil", "D’Arcy", "Ana M.", "Łucja", "Мария", "美咲", "محمد", "प्रिया", "Zoe$combiningDots")) {
            assertEquals(name, UserProfile.onlyNameCharacters(name))
            assertTrue(name, UserProfile.validName(name))
        }
    }

    @Test
    fun digits_signs_emojis_and_line_breaks_are_left_out() {
        assertEquals("Kim", UserProfile.onlyNameCharacters("K1i2m\n🎤_@<>/!"))
    }

    @Test
    fun a_name_needs_a_letter_and_at_most_15_characters() {
        assertFalse(UserProfile.validName(""))
        assertFalse(UserProfile.validName("  "))
        assertFalse(UserProfile.validName("-.'"))
        assertFalse(UserProfile.validName("Kim7"))
        assertTrue(UserProfile.validName("a".repeat(15)))
        assertFalse(UserProfile.validName("a".repeat(16)))
    }
}
