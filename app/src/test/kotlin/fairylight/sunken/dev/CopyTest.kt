package fairylight.sunken.dev

import fairylight.core.event.EventInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Wording rules that hold across all texts of a language (terms the app uses for one thing). */
class CopyTest {
    private companion object {
        val SPACED_DASH = Regex("\\s[–—]\\s")
    }

    private val english = texts("values")
    private val german = texts("values-de")

    @Test
    fun english_calls_the_guest_field_the_wristband_number() {
        val offenders = english.filterValues { it.contains("wrist number", ignoreCase = true) }

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun german_calls_a_zone_a_zone() {
        val offenders = german.filterValues { it.contains("Bereich") }

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun the_default_zones_of_a_new_event_fit_its_zone_limits() {
        listOf(english, german).forEach { texts ->
            val zones = texts.filterKeys { it.startsWith("organizer_default_zones[") }.values

            assertEquals(3, zones.size)
            assertEquals(emptyList<String>(), zones.filter { it.length > EventInfo.MAX_NEW_ZONE_LENGTH })
        }
    }

    @Test
    fun the_stationary_phone_is_called_a_beacon() {
        val offenders = english.filterValues { it.contains("anchor", ignoreCase = true) } +
            german.filterValues { it.contains("Anker") }

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun alert_means_only_a_guest_call_and_the_broadcast_is_a_message_to_all_guests() {
        val offenders = english.filterValues { text -> listOf("alarms", "public alert", "alerts on guest").any { text.contains(it, ignoreCase = true) } } +
            german.filterValues { text -> listOf("Öffentliche Nachricht", "Hinweis").any { text.contains(it) } }

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun the_guest_tutorial_and_notification_use_the_status_texts_the_guest_sees() {
        listOf(english, german).forEach { texts ->
            val statuses = listOf("guest_state_received", "guest_state_coming").map { texts.getValue(it).removeSuffix(".") }

            assertEquals(statuses, statuses.filter { it in texts.getValue("tutorial_watch") })
            assertEquals(texts.getValue("guest_state_received"), texts.getValue("reply_received"))
        }
    }

    @Test
    fun the_status_choice_pairs_free_with_busy() {
        listOf(english, german).forEach { texts ->
            assertEquals(texts.getValue("team_status_free"), texts.getValue("team_free"))
            assertEquals(texts.getValue("team_status_busy"), texts.getValue("team_busy"))
        }
    }

    @Test
    fun german_marks_optional_fields_as_optional() {
        val offenders = german.filterValues { it.contains("freiwillig", ignoreCase = true) }

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun one_english_text_has_one_german_translation() {
        val translations = english.entries.filter { it.key in german }.groupBy({ it.value }, { german.getValue(it.key) })

        val offenders = translations.filterValues { it.toSet().size > 1 }

        assertEquals(emptyMap<String, List<String>>(), offenders)
    }

    @Test
    fun german_spells_the_same_way_everywhere() {
        val offenders = german.filterValues { text -> listOf(" …", "Team-Mitglied", "*innen", "für das Team").any { text.contains(it) } }

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun the_organizer_form_says_event_not_party() {
        val form = { key: String -> (key.startsWith("organizer_") || key.startsWith("settings_organize")) && !key.startsWith("organizer_default_name") }

        val offenders = (english + german.mapKeys { "de:${it.key}" }).filter { (key, text) -> form(key.removePrefix("de:")) && text.contains("party", ignoreCase = true) }

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun what_passes_calls_on_is_a_fairylight_device_as_beacons_count_too() {
        val offenders = english.filterValues { text -> listOf("phone nearby", "phones nearby", "nearby phone", "phones in range", "from phone to phone to the team").any { text.contains(it, ignoreCase = true) } } +
            german.filterValues { text -> listOf("Handy in der Nähe", "Handys in der Nähe", "Handys in Reichweite", "von Handy zu Handy ans Team").any { text.contains(it, ignoreCase = true) } }.mapKeys { "de:${it.key}" }

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun no_text_joins_sentences_with_a_spaced_dash() {
        val offenders = (english + german.mapKeys { "de:${it.key}" }).filterValues(::hasSpacedDash)

        assertEquals(emptyMap<String, String>(), offenders)
    }

    @Test
    fun no_website_text_joins_sentences_with_a_spaced_dash() {
        val pages = File("../site").walkTopDown().filter { it.extension == "html" }.toList()

        val offenders = pages.flatMap { page -> page.readLines().filter(::hasSpacedDash).map { "${page.path}: ${it.trim()}" } }

        assertEquals(4, pages.size)
        assertEquals(emptyList<String>(), offenders)
    }

    /** A dash with space on both sides (also a no-break space, written or as `&nbsp;`), the sentence connector the copy avoids. */
    private fun hasSpacedDash(text: String): Boolean = SPACED_DASH.containsMatchIn(text.replace("&nbsp;", " "))

    /** Every translatable text of the app in one language, keyed by resource name (plurals and arrays per item). */
    private fun texts(folder: String): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$folder/strings.xml"))
        val root = document.documentElement
        val raw = buildMap {
            for (i in 0 until root.childNodes.length) {
                val node = root.childNodes.item(i) as? Element ?: continue
                if (node.getAttribute("translatable") == "false") continue
                val name = node.getAttribute("name")
                val items = node.getElementsByTagName("item")
                if (items.length == 0) put(name, node.textContent)
                for (j in 0 until items.length) {
                    val item = items.item(j) as Element
                    put("$name[${item.getAttribute("quantity").ifEmpty { j.toString() }}]", item.textContent)
                }
            }
        }
        return raw.mapValues { (_, text) -> if (text.startsWith("@string/")) raw.getValue(text.removePrefix("@string/")) else text }
    }
}
