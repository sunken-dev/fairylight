package fairylight.sunken.dev.ui.team

/** What each tab shows, as keys: a key not seen before is news for that tab. */
internal data class TabContent(val alerts: Set<String>, val chat: Set<String>, val team: Set<String>) {
    companion object {
        fun of(ui: TeamUi) = TabContent(
            alerts = ui.alerts.map { "a" + it.id.value }.toSet() +
                ui.sightings.map { "s" + it.entry.id.value } +
                ui.missing.map { "m" + it.id.value },
            // Own messages are no news.
            chat = ui.broadcasts.filter { ui.myMember == null || it.member != ui.myMember }.map { it.id.value.toString() }.toSet(),
            // A new teammate or a changed name, pronouns or status.
            team = ui.statuses.map { "${it.member}|${it.name}|${it.pronouns}|${it.busy}|${it.offDuty}" }.toSet(),
        )
    }
}

internal fun hasNews(current: Set<String>, seen: Set<String>): Boolean = !seen.containsAll(current)
