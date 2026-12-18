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
    fun it_does_not_flicker_at_the_far_border() {
        val words = DistanceWords()
        assertEquals(Distance.NEARBY, words.update(-79))
        assertEquals(Distance.NEARBY, words.update(-83))
        assertEquals(Distance.FAR, words.update(-85))
        assertEquals(Distance.FAR, words.update(-77))
        assertEquals(Distance.NEARBY, words.update(-75))
    }
}
