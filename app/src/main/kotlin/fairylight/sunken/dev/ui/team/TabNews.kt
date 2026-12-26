package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What a member can have seen or not on each tab, as marks: "thing" or "thing:state" for one whose changes are news too. */
internal data class TabContent(val alerts: Set<String>, val chat: Set<String>, val team: Set<String>) {
    companion object {
        fun of(ui: TeamUi) = TabContent(
            alerts = ui.alerts.map { "a" + it.id.value }.toSet() +
                ui.sightings.map { "s" + it.entry.id.value } +
                ui.missing.map { "m" + it.id.value },
            // Own messages are no news.
            chat = ui.broadcasts.filter { ui.myMember == null || it.member != ui.myMember }.map { "c" + it.id.value }.toSet(),
            // A new teammate or a changed name, pronouns or status; hashed, as the marks are stored and names need not be.
            team = ui.statuses.map { "t${it.member}:" + listOf(it.name, it.pronouns, it.busy, it.offDuty).hashCode() }.toSet(),
        )
    }
}

/**
 * What this member has looked at on the tabs of tonight's team home, so a tab shows a dot only for
 * the rest. It starts with what was [stored] and hands every change to [save].
 */
@Stable
class SeenNews(stored: Set<String> = emptySet(), private val save: (Set<String>) -> Unit = {}) {
    private var seen by mutableStateOf(stored)

    fun hasNews(content: Set<String>): Boolean = !seen.containsAll(content)

    /** Marks [content] as seen. What is missing from it stays seen: after a restart a tab fills up only bit by bit. */
    fun see(content: Set<String>) {
        if (!hasNews(content)) return
        val things = content.mapTo(HashSet(), ::thing)
        seen = seen.filterTo(LinkedHashSet()) { thing(it) !in things } + content
        save(seen)
    }

    private fun thing(mark: String) = mark.substringBefore(':')
}
