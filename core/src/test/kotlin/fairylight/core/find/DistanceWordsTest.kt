package fairylight.core.find

import kotlin.test.Test
import kotlin.test.assertEquals

class DistanceWordsTest {
    @Test
    fun strong_is_near_weak_is_far() {
        assertEquals(Distance.NEAR, DistanceWords().update(-50))
        assertEquals(Distance.NEARBY, DistanceWords().update(-70))
        assertEquals(Distance.FAR, DistanceWords().update(-90))
    }

    @Test
    fun it_does_not_flicker_at_a_border() {
        val words = DistanceWords()
        assertEquals(Distance.NEAR, words.update(-62))
        repeat(3) {
            assertEquals(Distance.NEAR, words.update(-64))
            assertEquals(Distance.NEAR, words.update(-62))
        }
        assertEquals(Distance.NEAR, words.update(-66))
        assertEquals(Distance.NEARBY, words.update(-68))
        assertEquals(Distance.NEARBY, words.update(-60))
        assertEquals(Distance.NEAR, words.update(-58))
    }

    @Test
    fun near_turns_nearby_exactly_4_db_past_its_border_and_back_exactly_4_db_inside() {
        val words = DistanceWords()
        assertEquals(Distance.NEAR, words.update(-63))
        assertEquals(Distance.NEAR, words.update(-66))
        assertEquals(Distance.NEARBY, words.update(-67))
        assertEquals(Distance.NEARBY, words.update(-60))
        assertEquals(Distance.NEAR, words.update(-59))
    }

    @Test
    fun nearby_turns_far_exactly_4_db_past_its_border_and_back_exactly_4_db_inside() {
        val words = DistanceWords()
        assertEquals(Distance.NEARBY, words.update(-80))
        assertEquals(Distance.NEARBY, words.update(-83))
        assertEquals(Distance.FAR, words.update(-84))
        assertEquals(Distance.FAR, words.update(-77))
        assertEquals(Distance.NEARBY, words.update(-76))
    }

    @Test
    fun from_near_far_needs_the_same_margin_as_from_nearby() {
        val words = DistanceWords()
        assertEquals(Distance.NEAR, words.update(-50))
        assertEquals(Distance.NEARBY, words.update(-83))
        assertEquals(Distance.FAR, words.update(-84))
    }

    @Test
    fun from_far_near_needs_the_same_margin_as_from_nearby() {
        val words = DistanceWords()
        assertEquals(Distance.FAR, words.update(-95))
        assertEquals(Distance.NEARBY, words.update(-60))
        assertEquals(Distance.NEAR, words.update(-59))
    }

    @Test
    fun a_jump_across_both_borders_changes_the_word_in_one_step() {
        val words = DistanceWords()
        assertEquals(Distance.NEAR, words.update(-50))
        assertEquals(Distance.FAR, words.update(-95))
        assertEquals(Distance.NEAR, words.update(-50))
    }

    @Test
    fun it_does_not_flicker_at_the_far_border() {
        val words = DistanceWords()
        assertEquals(Distance.NEARBY, words.update(-79))
        assertEquals(Distance.NEARBY, words.update(-83))
        assertEquals(Distance.FAR, words.update(-85))
        assertEquals(Distance.FAR, words.update(-77))
        assertEquals(Distance.NEARBY, words.update(-75))
    }
}
