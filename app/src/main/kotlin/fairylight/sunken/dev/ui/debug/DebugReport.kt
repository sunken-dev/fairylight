package fairylight.sunken.dev.ui.debug

import fairylight.sunken.dev.service.Redaction

/** The headings of the exported report and what it says under an empty one, in the language of the screen. */
data class ReportHeadings(
    val topics: Map<DebugTopic, String>,
    val peers: String,
    val noPeers: String,
    val messages: String,
    val noMessages: String,
    val log: String,
)

/**
 * Everything the debug screen shows, as plain text for sharing, ending with the heading
 * under which the technical log follows. It is built from the screen's own state, so it carries the
 * same shortened ids and nothing more.
 */
fun debugReport(ui: DebugUi, headings: ReportHeadings): String = buildString {
    ui.sections.forEach { section ->
        block(headings.topics.getValue(section.topic), section.lines.map(DebugLine::toString))
    }
    block(headings.peers, ui.peers.map(::peerLine).ifEmpty { listOf(headings.noPeers) })
    block(headings.messages, ui.messages.map(MessageRow::line).ifEmpty { listOf(headings.noMessages) })
    appendLine(headings.log)
}

private fun StringBuilder.block(heading: String, lines: List<String>) {
    appendLine(heading)
    lines.forEach(::appendLine)
    appendLine()
}

private fun peerLine(row: PeerRow): String {
    val signal = row.rssi?.let { "$it dBm" } ?: "signal unknown"
    val synced = row.secondsSinceSync?.let { "synced ${it}s ago" } ?: "never synced"
    return "${Redaction.shortId(row.peer.value)} · $signal · $synced"
}
