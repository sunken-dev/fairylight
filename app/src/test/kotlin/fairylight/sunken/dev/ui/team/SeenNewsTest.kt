package fairylight.sunken.dev.ui.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeenNewsTest {
    private val saved = mutableListOf<Set<String>>()

    @Test
    fun what_was_seen_before_is_no_news_when_it_comes_back_bit_by_bit() {
        val news = SeenNews(setOf("a1", "a2")) { saved += it }
        news.see(emptySet())
        news.see(setOf("a2"))
        assertFalse(news.hasNews(setOf("a1", "a2")))
        assertTrue(news.hasNews(setOf("a1", "a3")))
        assertEquals("nothing new, nothing saved", emptyList<Set<String>>(), saved)
    }

    @Test
    fun a_state_seen_earlier_is_news_again_after_another_one() {
        val news = SeenNews { saved += it }
        news.see(setOf("t3:free", "t4:free"))
        news.see(setOf("t3:busy"))
        assertTrue(news.hasNews(setOf("t3:free")))
        assertFalse(news.hasNews(setOf("t3:busy", "t4:free")))
        assertEquals(setOf("t3:busy", "t4:free"), saved.last())
    }
}
