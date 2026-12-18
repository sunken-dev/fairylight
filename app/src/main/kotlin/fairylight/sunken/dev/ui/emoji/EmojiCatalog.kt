package fairylight.sunken.dev.ui.emoji

import java.util.Locale

/**
 * One emoji to choose from: its [group] (as in the picker's group list), its skin tone [variants],
 * its English and German names and its search [keywords] in both languages, lower case.
 */
data class EmojiEntry(val group: Int, val emoji: String, val variants: List<String>, val nameEn: String, val nameDe: String, val keywords: List<String>) {
    fun name(german: Boolean): String = if (german) nameDe else nameEn

    // Prepared with the entry, when the catalog is read off the main thread, so a search only compares.

    /** Every word of the names and keywords, for search. */
    internal val words: List<String> = keywords.flatMap(::wordsOf).distinct()

    /** Both names, lower case. */
    internal val names: List<String> = listOf(nameEn.lowercase(Locale.ROOT), nameDe.lowercase(Locale.ROOT))

    internal val nameWords: List<List<String>> = names.map(::wordsOf)
}

/** The emojis of the picker, in Unicode's order, as written by tools/emoji/generate_catalog.py. */
class EmojiCatalog(val entries: List<EmojiEntry>) {
    /**
     * The emojis with a word starting with each word of [query], in English or German, whatever the
     * case. The likeliest first: whole-word matches before ones that only start a word; among them a
     * few common reactions ([FAVOURITES]) first; then by how well a name matches (the same; with each
     * word whole; starting with the query; each word starting one of its words; keywords only),
     * shorter names first; otherwise in catalog order.
     */
    fun search(query: String): List<EmojiEntry> {
        val wanted = wordsOf(query.lowercase(Locale.ROOT))
        if (wanted.isEmpty()) return emptyList()
        val phrase = wanted.joinToString(" ")
        return entries
            .filter { entry -> wanted.all { part -> entry.words.any { it.startsWith(part) } } }
            .map { entry -> Ranked(entry, nameMatch(entry, wanted, phrase), wanted.all { it in entry.words }) }
            .sortedWith(
                compareBy<Ranked> { if (it.wholeWords) 0 else 1 }
                    .thenBy { if (it.favourite < FAVOURITES.size) 0 else 1 }
                    .thenBy { it.nameMatch }
                    .thenBy { it.favourite }
                    .thenBy { if (it.nameMatch < KEYWORDS_ONLY) it.entry.names.minOf(String::length) else 0 },
            )
            .map { it.entry }
    }

    /** [wholeWords]: every word of the search is a whole word of the emoji's, not only the start of one. */
    private class Ranked(val entry: EmojiEntry, val nameMatch: Int, val wholeWords: Boolean) {
        val favourite = FAVOURITES.indexOf(entry.emoji).let { if (it < 0) FAVOURITES.size else it }
    }

    private fun nameMatch(entry: EmojiEntry, wanted: List<String>, phrase: String): Int = when {
        entry.names.any { it == phrase } -> 0
        entry.nameWords.any { words -> wanted.all { it in words } } -> 1
        entry.names.any { it.startsWith(phrase) } -> 2
        entry.nameWords.any { words -> wanted.all { part -> words.any { it.startsWith(part) } } } -> 3
        else -> KEYWORDS_ONLY
    }

    companion object {
        /** Reads the catalog's lines, leaving out emojis and skin tones the phone cannot [canDraw]. */
        fun parse(lines: Sequence<String>, canDraw: (String) -> Boolean = { true }): EmojiCatalog = EmojiCatalog(
            lines.mapNotNull { line ->
                val fields = line.split('\t')
                if (fields.size != FIELDS || !canDraw(fields[1])) return@mapNotNull null
                EmojiEntry(
                    group = fields[0].toInt(),
                    emoji = fields[1],
                    variants = fields[2].split(' ').filter { it.isNotEmpty() && canDraw(it) },
                    nameEn = fields[3],
                    nameDe = fields[4],
                    keywords = fields[5].split('|').filter { it.isNotEmpty() },
                )
            }.toList(),
        )

        private const val FIELDS = 6
        private const val KEYWORDS_ONLY = 4

        /** The reactions people use most, first among the matches when they match at all. */
        private val FAVOURITES = listOf("❤️", "👍", "😂", "🔥", "🙏", "😀", "😊", "😍", "👌", "🎉", "👏", "😮", "😢")
    }
}

/** Splits names and keywords into words: at spaces and punctuation, keeping letters, digits, "+" (as in "+1") and apostrophes. */
private val WORD_BREAK = Regex("[^\\p{L}\\p{N}+’]+")

/**
 * The words of [text]. A typed straight apostrophe counts as the catalog's curly one. A word with an
 * apostrophe also gives its parts of two letters or more ("d’ivoire": "ivoire"), never one letter
 * alone, so the end of "woman’s" never matches by itself.
 */
private fun wordsOf(text: String): List<String> =
    text.replace('\'', '’').split(WORD_BREAK).filter { it.isNotEmpty() }.flatMap { word ->
        if ('’' !in word) listOf(word) else listOf(word) + word.split('’').filter { it.length >= 2 }
    }
