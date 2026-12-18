package fairylight.sunken.dev.ui.emoji

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The catalog the app ships (tools/emoji/generate_catalog.py) reads as the picker expects. */
class ShippedEmojiCatalogTest {
    private val catalog = File("src/main/assets/emoji/catalog.tsv").useLines { EmojiCatalog.parse(it) }

    @Test
    fun every_line_reads_and_the_groups_come_in_order() {
        assertTrue("${catalog.entries.size} emojis", catalog.entries.size > 1800)
        assertEquals((0..8).toList(), catalog.entries.map { it.group }.distinct())
    }

    @Test
    fun it_finds_the_default_reactions_in_english_and_german() {
        assertEquals("🦄", catalog.search("einhorn").first().emoji)
        assertEquals("🦄", catalog.search("unicorn").first().emoji)
        assertTrue(catalog.search("rotes herz").any { it.emoji == "❤️" })
        assertTrue(catalog.search("ok hand").any { it.emoji == "👌" })
    }

    @Test
    fun every_emoji_and_skin_tone_is_there_once_as_the_grid_needs_unique_keys() {
        val all = catalog.entries.flatMap { listOf(it.emoji) + it.variants }

        assertEquals(all.size, all.toSet().size)
    }

    @Test
    fun the_emoji_people_most_likely_mean_comes_first() {
        val expected = mapOf(
            "heart" to "❤️", "herz" to "❤️", "liebe" to "❤️", "love" to "❤️",
            "fire" to "🔥", "feuer" to "🔥", "sun" to "☀️", "sonne" to "☀️",
            "smile" to "😀", "lol" to "😂", "pray" to "🙏", "thumbs" to "👍", "daumen" to "👍",
            "unicorn" to "🦄", "einhorn" to "🦄", "party" to "🎉", "ok" to "👌",
        )

        val first = expected.mapValues { (query, _) -> catalog.search(query).firstOrNull()?.emoji }

        assertEquals(expected, first)
    }

    @Test
    fun skin_tones_belong_to_their_emoji() {
        assertEquals(listOf("👍🏻", "👍🏼", "👍🏽", "👍🏾", "👍🏿"), catalog.entries.single { it.emoji == "👍" }.variants)
    }
}
