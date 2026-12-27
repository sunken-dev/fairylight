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
    fun signs_emojis_and_line_breaks_are_left_out() {
        assertEquals("Kim", UserProfile.onlyNameCharacters("Kim\n🎤_@<>/!"))
    }

    @Test
    fun digits_of_any_script_tell_two_people_with_the_same_name_apart() {
        for (name in listOf("Kim 2", "2Kim", "محمد ٢")) {
            assertEquals(name, UserProfile.onlyNameCharacters(name))
            assertTrue(name, UserProfile.validName(name))
        }
    }

    @Test
    fun a_name_needs_a_letter_and_at_most_15_characters() {
        assertFalse(UserProfile.validName(""))
        assertFalse(UserProfile.validName("  "))
        assertFalse(UserProfile.validName("-.'"))
        assertFalse(UserProfile.validName("4711"))
        assertFalse(UserProfile.validName("Kim_"))
        assertTrue(UserProfile.validName("a".repeat(15)))
        assertFalse(UserProfile.validName("a".repeat(16)))
    }
}
