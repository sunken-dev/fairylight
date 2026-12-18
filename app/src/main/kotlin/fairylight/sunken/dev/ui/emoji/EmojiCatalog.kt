package fairylight.sunken.dev.ui.emoji

import java.util.Locale

/**
 * One emoji to choose from: its [group] (as in the picker's group list), its skin tone [variants],
 * its English and German names and its search [keywords] in both languages, lower case.
 */
data class EmojiEntry(val group: Int, val emoji: String, val variants: List<String>, val nameEn: String, val nameDe: String, val keywords: List<String>) {
    fun name(german: Boolean): String = if (german) nameDe else nameEn

    /** Every word of the names and keywords, for search. */
    internal val words: List<String> by lazy { keywords.flatMap { it.split(WORD_BREAK) }.filter { it.isNotEmpty() }.distinct() }
}

/** The emojis of the picker, in Unicode's order, as written by tools/emoji/generate_catalog.py. */
class EmojiCatalog(val entries: List<EmojiEntry>) {
    /**
     * The emojis with a word starting with each word of [query], in English or German, whatever the
     * case: those whose name starts with the query first, then in catalog order.
     */
    fun search(query: String): List<EmojiEntry> {
        val wanted = query.lowercase(Locale.ROOT).split(WORD_BREAK).filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return emptyList()
        val phrase = wanted.joinToString(" ")
        return entries
            .filter { entry -> wanted.all { part -> entry.words.any { it.startsWith(part) } } }
            .sortedBy { entry -> if (entry.nameEn.lowercase(Locale.ROOT).startsWith(phrase) || entry.nameDe.lowercase(Locale.ROOT).startsWith(phrase)) 0 else 1 }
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
    }
}

/** Splits names and keywords into words: at spaces and punctuation, keeping letters, digits and "+" (as in "+1"). */
private val WORD_BREAK = Regex("[^\\p{L}\\p{N}+]+")
