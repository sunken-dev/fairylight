package fairylight.sunken.dev.ui.emoji

import org.junit.Assert.assertEquals
import org.junit.Test

class EmojiCatalogTest {
    private val lines = """
0	😀		grinning face	grinsendes Gesicht	grinning face|grinsendes gesicht|happy|smile|fröhlich|lachen
0	❤️		red heart	rotes Herz	red heart|rotes herz|heart|love|herz|liebe
0	💔		broken heart	gebrochenes Herz	broken heart|gebrochenes herz|break|broken|heart|unicorn love|herz|kummer
1	👍	👍🏻 👍🏽	thumbs up	Daumen hoch	thumbs up|daumen hoch|+1|good|like|daumen
2	🦄		unicorn	Einhorn	unicorn|einhorn|face|gesicht
    """.trimIndent().lineSequence()

    private val catalog = EmojiCatalog.parse(lines)

    private fun found(query: String) = catalog.search(query).map { it.emoji }

    @Test
    fun each_line_is_an_emoji_with_its_group_skin_tones_and_names() {
        val thumbs = catalog.entries.single { it.emoji == "👍" }

        assertEquals(EmojiEntry(1, "👍", listOf("👍🏻", "👍🏽"), "thumbs up", "Daumen hoch", listOf("thumbs up", "daumen hoch", "+1", "good", "like", "daumen")), thumbs)
        assertEquals(listOf(0, 0, 0, 1, 2), catalog.entries.map { it.group })
    }

    @Test
    fun search_finds_the_start_of_any_word_in_english_or_german_whatever_the_case() {
        assertEquals(listOf("🦄"), found("Einh"))
        assertEquals(listOf("👍"), found("daumen"))
    }

    @Test
    fun every_word_of_the_search_has_to_match() {
        assertEquals(listOf("❤️", "💔"), found("herz"))
        assertEquals(listOf("💔"), found("broken heart"))
        assertEquals(listOf("❤️"), found("rotes  herz "))
    }

    @Test
    fun emojis_whose_name_starts_with_the_search_come_first_then_in_catalog_order() {
        assertEquals(listOf("🦄", "💔"), found("uni"))
        assertEquals(listOf("❤️", "💔"), found("heart"))
    }

    @Test
    fun an_apostrophe_keeps_a_word_whole_so_its_end_never_matches_alone() {
        val hats = EmojiCatalog.parse(sequenceOf(listOf("7", "👒", "", "woman’s hat", "Damenhut", "woman’s hat|damenhut").joinToString("\t")))

        assertEquals(listOf("👒"), hats.search("woman").map { it.emoji })
        assertEquals(emptyList<String>(), hats.search("s").map { it.emoji })
    }

    @Test
    fun a_typed_straight_apostrophe_finds_the_curly_one_and_the_parts_of_a_word_match_too() {
        val lines = sequenceOf(
            listOf("4", "🕐", "", "one o’clock", "ein Uhr", "one o’clock|clock").joinToString("\t"),
            listOf("8", "🇨🇮", "", "flag: Côte d’Ivoire", "Flagge: Côte d’Ivoire", "flag: côte d’ivoire").joinToString("\t"),
        )
        val catalog = EmojiCatalog.parse(lines)

        assertEquals(listOf("🕐"), catalog.search("o'clock").map { it.emoji })
        assertEquals(listOf("🇨🇮"), catalog.search("ivoire").map { it.emoji })
    }

    @Test
    fun a_blank_search_finds_nothing() {
        assertEquals(emptyList<String>(), found("  "))
    }

    @Test
    fun emojis_and_skin_tones_the_phone_cannot_draw_are_left_out() {
        val drawable = EmojiCatalog.parse(lines, canDraw = { it != "🦄" && it != "👍🏻" })

        assertEquals(listOf("😀", "❤️", "💔", "👍"), drawable.entries.map { it.emoji })
        assertEquals(listOf("👍🏽"), drawable.entries.single { it.emoji == "👍" }.variants)
    }
}
