package fairylight.sunken.dev.ui.history

import androidx.compose.foundation.layout.Arrangement
import fairylight.sunken.dev.ui.common.EmptyState
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.AlertReply
import fairylight.core.BeaconReport
import fairylight.core.BeaconSetupMessage
import fairylight.core.Body
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestCancel
import fairylight.core.PublicAlert
import fairylight.core.PublicAlertWithdrawal
import fairylight.core.ReplyKind
import fairylight.core.TeamHeartbeat
import fairylight.core.TeamPayload
import fairylight.core.WristNumber
import fairylight.core.ZoneId
import fairylight.core.team.ChatMessage
import fairylight.core.team.TeamBoard
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.team.TabularNumbers
import fairylight.sunken.dev.ui.team.clockTime

enum class HistoryKind { HELP_CALL, RECEIVED, COMING, RESOLVED, CANCELLED, IDENTITY, TEAM, NETWORK, PUBLIC, PUBLIC_REMOVED }

/** One message this phone holds, as the event history shows it; [encrypted]: sent encrypted; [readable]: this phone could open it. */
data class HistoryItem(
    val id: Long,
    val atWall: Long,
    val kind: HistoryKind,
    val encrypted: Boolean,
    val readable: Boolean = true,
    val zone: ZoneId? = null,
    val text: String? = null,
    val team: TeamMessage? = null,
    /** For a chat message: how the team's chat shows it now, after its sender's edits or delete. */
    val chat: ChatMessage? = null,
    /** Only passed on by this phone: it belongs to another event, so nothing of its content is shown. */
    val otherEvent: Boolean = false,
)

/**
 * Everything this phone holds for tonight, newest first. Team messages and wrist numbers are read
 * with [readTeam] / [readWrist] (a team phone's keys); what they cannot open stays encrypted.
 */
fun historyOf(held: List<Envelope>, ownEvent: EventId?, nowWall: Long, readTeam: (Body) -> TeamMessage?, readWrist: (WristNumber) -> String?): List<HistoryItem> =
    held.map { historyItemOf(it, ownEvent, nowWall, readTeam, readWrist) }.sortedByDescending { it.atWall }.let(::withChatState)

/** One held message as the history shows it, read like in [historyOf], before [withChatState]. */
fun historyItemOf(env: Envelope, ownEvent: EventId?, nowWall: Long, readTeam: (Body) -> TeamMessage?, readWrist: (WristNumber) -> String?): HistoryItem {
    if (env.eventId != ownEvent) return ofOtherEvent(historyItemOf(env, env.eventId, nowWall, readTeam = { null }, readWrist = { null }))
    val at = nowWall - env.ageMillis
    val id = env.id.value
    return when (val body = env.body) {
        is GuestAlert -> HistoryItem(id, at, HistoryKind.HELP_CALL, encrypted = false, zone = body.zone)
        is AlertReply -> HistoryItem(id, at, replyHistoryKind(body.kind), encrypted = false)
        is WristNumber -> readWrist(body).let { HistoryItem(id, at, HistoryKind.IDENTITY, encrypted = true, readable = it != null, text = it) }
        is TeamPayload -> readTeam(body).let { HistoryItem(id, at, HistoryKind.TEAM, encrypted = true, readable = it != null, team = it) }
        is TeamHeartbeat -> readTeam(body).let {
            // Heartbeats also repeat a member's status; that reads as the team message it is.
            val kind = if (it is TeamMessage.Status) HistoryKind.TEAM else HistoryKind.NETWORK
            HistoryItem(id, at, kind, encrypted = true, readable = it != null, team = it)
        }
        is BeaconReport -> readTeam(body).let {
            val kind = if (it is TeamMessage.AlertZone) HistoryKind.TEAM else HistoryKind.NETWORK
            HistoryItem(id, at, kind, encrypted = true, readable = it != null, team = it)
        }
        is BeaconSetupMessage -> HistoryItem(id, at, HistoryKind.NETWORK, encrypted = true, readable = false)
        is PublicAlert -> HistoryItem(id, at, HistoryKind.PUBLIC, encrypted = false, text = body.text)
        is PublicAlertWithdrawal -> HistoryItem(id, at, HistoryKind.PUBLIC_REMOVED, encrypted = false)
        is GuestCancel -> HistoryItem(id, at, HistoryKind.CANCELLED, encrypted = false)
    }
}

private fun replyHistoryKind(kind: ReplyKind): HistoryKind = when (kind) {
    ReplyKind.RECEIVED -> HistoryKind.RECEIVED
    ReplyKind.COMING -> HistoryKind.COMING
    ReplyKind.RESOLVED -> HistoryKind.RESOLVED
}

private fun ofOtherEvent(item: HistoryItem): HistoryItem = item.copy(otherEvent = true, zone = null, text = null)

/**
 * Chat messages as the team's chat shows them (TeamBoard): a message's row has its latest text or
 * says it was deleted, never the deleted text, and edits, deletes, reactions and pins are no rows of their own.
 */
fun withChatState(items: List<HistoryItem>): List<HistoryItem> {
    val changes = items.filter {
        it.team is TeamMessage.Broadcast || it.team is TeamMessage.BroadcastEdit || it.team is TeamMessage.BroadcastDelete ||
            it.team is TeamMessage.BroadcastReaction || it.team is TeamMessage.BroadcastPin
    }
    if (changes.isEmpty()) return items
    val board = TeamBoard(capacity = changes.size)
    changes.forEach { board.onMessage(it.team!!) }
    val chat = board.broadcasts.value.associateBy { it.id }
    return items.mapNotNull { item ->
        when (val message = item.team) {
            is TeamMessage.BroadcastEdit, is TeamMessage.BroadcastDelete, is TeamMessage.BroadcastReaction, is TeamMessage.BroadcastPin -> null
            is TeamMessage.Broadcast -> item.copy(chat = chat[message.id])
            else -> item
        }
    }
}

/** Settings › Event history: every message received tonight, readable ones with their content. */
@Composable
fun EventHistoryScreen(items: List<HistoryItem>, zones: List<String>, onBack: () -> Unit) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.history_title),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back)) }
                },
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyState(rememberVectorPainter(Icons.Filled.DateRange), stringResource(R.string.history_empty))
            }
            return@Scaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { it.id }) { item -> HistoryRow(item, zones) }
        }
    }
}

@Composable
private fun HistoryRow(item: HistoryItem, zones: List<String>) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(kindLabel(item.kind)), style = MaterialTheme.typography.titleSmall)
                // Sent encrypted: the lock stays; a team phone that can open it shows what it says.
                val shown = when {
                    item.otherEvent -> stringResource(R.string.history_other_event)
                    item.encrypted && !item.readable -> stringResource(R.string.history_encrypted)
                    else -> detail(item, zones)
                }
                if (item.encrypted || shown != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (item.encrypted) {
                            Icon(Icons.Filled.Lock, contentDescription = stringResource(R.string.history_encrypted_lock), modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (shown != null) Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(clockTime(item.atWall), style = MaterialTheme.typography.labelMedium.merge(TabularNumbers), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private fun kindLabel(kind: HistoryKind): Int = when (kind) {
    HistoryKind.HELP_CALL -> R.string.history_help_call
    HistoryKind.RECEIVED -> R.string.history_received
    HistoryKind.COMING -> R.string.history_coming
    HistoryKind.RESOLVED -> R.string.tile_resolved
    HistoryKind.IDENTITY -> R.string.history_identity
    HistoryKind.TEAM -> R.string.history_team
    HistoryKind.NETWORK -> R.string.history_network
    HistoryKind.PUBLIC -> R.string.history_public
    HistoryKind.PUBLIC_REMOVED -> R.string.history_public_removed
    HistoryKind.CANCELLED -> R.string.history_cancelled
}

@Composable
private fun detail(item: HistoryItem, zones: List<String>): String? {
    val unknown = stringResource(R.string.alert_zone_unknown)
    val zone = { id: ZoneId? -> id?.value?.let(zones::getOrNull) ?: unknown }
    return when (item.kind) {
        HistoryKind.HELP_CALL -> zone(item.zone)
        HistoryKind.IDENTITY, HistoryKind.PUBLIC -> item.text
        HistoryKind.TEAM -> when (val m = item.team) {
            is TeamMessage.Sighting -> stringResource(R.string.history_team_report, m.who ?: "?", zone(m.zone), m.reporter)
            is TeamMessage.Broadcast -> {
                val shown = item.chat
                when {
                    shown?.deleted == true -> stringResource(R.string.history_team_chat_deleted, m.from)
                    shown?.edited == true -> stringResource(R.string.history_team_chat_edited, m.from, shown.text)
                    else -> stringResource(R.string.history_team_chat, m.from, m.text)
                }
            }
            // Shown through the message they change (withChatState), or not at all (reactions, pins).
            is TeamMessage.BroadcastEdit, is TeamMessage.BroadcastDelete, is TeamMessage.BroadcastReaction, is TeamMessage.BroadcastPin -> null
            is TeamMessage.Status -> stringResource(
                when {
                    m.left -> R.string.note_status_left
                    m.offDuty -> R.string.note_status_guest_mode
                    m.busy -> R.string.note_status_busy
                    else -> R.string.note_status_free
                },
                m.name,
            )
            is TeamMessage.Missing -> stringResource(R.string.missing_card_title, m.who)
            is TeamMessage.Found -> stringResource(R.string.missing_found_by, m.by)
            is TeamMessage.TeamCall -> stringResource(R.string.ringing_title_team, m.from) + " · " + zone(m.zone)
            is TeamMessage.Coming -> stringResource(R.string.team_call_coming_by, m.by)
            is TeamMessage.AlertResolved -> stringResource(R.string.history_resolved, m.by)
            is TeamMessage.AlertZone -> zone(m.zone)
            is TeamMessage.Neighbors, null -> null
        }
        else -> null
    }
}
