package fairylight.sunken.dev.ui.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TeamTitleTest {
    @Test
    fun the_initials_are_the_first_letter_of_every_word_in_capitals() {
        assertEquals("SCPITG", eventInitials("Summer closing party in the garden"))
        assertEquals("MG", eventInitials("Mittsommernacht Gartenfest"))
    }

    @Test
    fun a_hyphenated_word_counts_as_one() {
        assertEquals("SC", eventInitials("Summer Closing-Celebration"))
    }

    @Test
    fun numbers_stay_whole_and_stand_apart() {
        assertEquals("SCP 2026", eventInitials("Summer closing party 2026"))
        assertEquals("R 2026 G", eventInitials("Rave 2026 Garden"))
    }

    @Test
    fun signs_are_left_out() {
        assertEquals("SB", eventInitials("Sommer & Bass"))
        assertEquals("SB", eventInitials(" „Sommer“  (Bass) "))
        assertNull(eventInitials("– &"))
    }

    @Test
    fun one_word_has_no_initials() {
        assertNull(eventInitials("Sommernacht"))
        assertNull(eventInitials(""))
    }

    @Test
    fun a_name_is_only_shortened_as_far_as_it_has_to_be() {
        assertEquals("Rave Night", fittingEventName("Rave Night") { true })
        assertEquals("RN", fittingEventName("Rave Night") { it.length <= 4 })
        assertEquals("Mitt…", fittingEventName("Mittsommernacht") { it.length <= 5 })
        assertEquals("SCP…", fittingEventName("Summer closing party in the garden") { it.length <= 4 })
        assertEquals("…", fittingEventName("Mittsommernacht") { false })
    }

    @Test
    fun an_emoji_is_never_cut_in_half() {
        assertEquals("Rave…", fittingEventName("Rave🎉🎉") { it.length <= 6 })
    }
}
