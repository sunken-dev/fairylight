package fairylight.sunken.dev.ui.team

import fairylight.sunken.dev.ui.common.StickyBar
import fairylight.sunken.dev.ui.common.EmptyState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import fairylight.sunken.dev.ui.common.announces
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.lazy.rememberLazyListState
import fairylight.core.MessageId
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.ui.unit.dp
import fairylight.core.team.ChatMessage
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.R

/**
 * The team chat, laid out like a messenger: newest at the bottom, own messages on the right,
 * others on the left with the sender's name, the time small under each text. The input sits at
 * the bottom and rises with the keyboard, taking the list with it. It takes only what it shows, not
 * the whole [TeamUi], so the team home's clock tick passes it by.
 */
@Composable
internal fun ChatTab(
    broadcasts: List<ChatMessage>,
    myMember: Long?,
    actions: TeamActions,
    top: @Composable (gap: Modifier) -> Unit = {},
    snackbar: @Composable () -> Unit = {},
    /** What the chat search looks for, marked in the messages; null while not searching. */
    searchQuery: String? = null,
    /** The search match on show: scrolled to and set apart. */
    currentMatch: MessageId? = null,
) {
    val listState = rememberLazyListState()
    // The sender (member id) whose messages are set apart; a tap on one of theirs ends it.
    var highlightedMember by rememberSaveable { mutableStateOf<Long?>(null) }
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(currentMatch) {
        val index = broadcasts.indexOfFirst { it.id == currentMatch }
        if (index < 0) return@LaunchedEffect
        if (reducedMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index)
    }
    var message by rememberSaveable { mutableStateOf("") }
    val send = {
        if (message.isNotBlank()) {
            actions.broadcast(message)
            message = ""
        }
    }
    // The keyboard inset is applied during layout, frame by frame with the keyboard animation, without recomposing the chat.
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
    val warningsMax = maxHeight * WARNINGS_MAX_SHARE
    Column(Modifier.fillMaxSize()) {
        // Above the list, not in it, so they stay while the messages scroll; many large ones scroll
        // on their own, so the messages keep most of the room.
        Box(Modifier.fillMaxWidth().heightIn(max = warningsMax).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            top(Modifier.padding(top = 8.dp))
        }
        // Messages from teammates that arrive while the chat is open are announced here, as their
        // notification stays quiet then (TeamNotes); the newest one is said. The line falls silent
        // before each message, so the same words again are said again, and after it, so it leaves
        // no stop for screen readers behind.
        val atOpen = remember { broadcasts.map { it.id }.toSet() }
        val arrived = broadcasts.firstOrNull { it.id !in atOpen && it.member != myMember && !it.deleted }
        val announcement = arrived?.let { stringResource(R.string.chat_announce, it.from, it.text) }.orEmpty()
        var said by remember { mutableStateOf("") }
        LaunchedEffect(arrived?.id) {
            said = ""
            if (announcement.isEmpty()) return@LaunchedEffect
            delay(ANNOUNCE_SILENCE_MILLIS)
            said = announcement
            delay(ANNOUNCE_HOLD_MILLIS)
            said = ""
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (broadcasts.isEmpty()) {
                // Centred in the room below the warnings while it fits; with large text it scrolls.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val room = maxHeight
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = room), verticalArrangement = Arrangement.Center) {
                        EmptyState(painterResource(R.drawable.ic_tab_chat), stringResource(R.string.chat_empty))
                    }
                }
            }
            // Newest first, drawn from the bottom up, so the chat opens at the latest message.
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(broadcasts, key = { _, it -> it.id.value }) { index, broadcast ->
                    val mine = myMember != null && broadcast.member == myMember
                    val older = broadcasts.getOrNull(index + 1)
                    val firstOfRun = older == null || older.member != broadcast.member || older.from != broadcast.from
                    ChatBubble(
                        broadcast, mine, showName = !mine && firstOfRun,
                        searchQuery = searchQuery, currentMatch = broadcast.id == currentMatch,
                        highlighted = broadcast.member == highlightedMember,
                        onTap = { highlightedMember = if (highlightedMember == broadcast.member) null else broadcast.member },
                        modifier = Modifier.padding(top = if (firstOfRun) 6.dp else 0.dp),
                    )
                }
            }
            // Says the arrived message; a line at the list's bottom edge, so the list itself is no live region.
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).announces(said))
            // The undo offer sits over the list's bottom, above the input, never over it.
            Box(Modifier.align(Alignment.BottomCenter)) { snackbar() }
        }
        StickyBar(atScreenBottom = false) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = message,
                onValueChange = { message = it.take(TeamMessage.MAX_BROADCAST_LENGTH) },
                // A label, not a placeholder: it stays once text is typed.
                label = { Text(stringResource(R.string.team_broadcast_label)) },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(onClick = send, enabled = message.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.team_broadcast_send))
            }
        }
        }
    }
    }
}

/**
 * How long the announcer line stays silent before a message: well beyond the 100 ms over which
 * Compose gathers semantics changes into one, so screen readers notice the silence.
 */
private const val ANNOUNCE_SILENCE_MILLIS = 500L

/** How long the announcer line holds a message: long enough for screen readers to pick it up. */
private const val ANNOUNCE_HOLD_MILLIS = 2_000L

/** At most this share of the chat's height goes to warnings. */
private const val WARNINGS_MAX_SHARE = 0.4f

@Composable
private fun ChatBubble(
    broadcast: ChatMessage,
    mine: Boolean,
    showName: Boolean,
    searchQuery: String?,
    currentMatch: Boolean,
    highlighted: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val states = listOfNotNull(
        stringResource(R.string.chat_search_current).takeIf { currentMatch },
        stringResource(R.string.chat_highlighted).takeIf { highlighted },
    ).joinToString(", ")
    val tapLabel = when {
        highlighted -> stringResource(R.string.chat_highlight_stop)
        mine -> stringResource(R.string.chat_highlight_mine)
        else -> stringResource(R.string.chat_highlight, broadcast.from)
    }
    // The corner nearest the sender's side stays sharp, like a speech bubble's tail.
    val shape = if (mine) RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
    Box(modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            shape = shape,
            color = when {
                highlighted -> colors.secondaryContainer
                mine -> colors.primaryContainer
                else -> colors.surfaceContainerHigh
            },
            contentColor = when {
                highlighted -> colors.onSecondaryContainer
                mine -> colors.onPrimaryContainer
                else -> colors.onSurface
            },
            border = when {
                currentMatch -> BorderStroke(2.dp, colors.primary)
                highlighted -> BorderStroke(2.dp, colors.secondary)
                else -> null
            },
            modifier = Modifier.widthIn(max = 300.dp)
                .clip(shape)
                .combinedClickable(onClickLabel = tapLabel, onClick = onTap)
                .semantics(mergeDescendants = true) {
                    if (states.isNotEmpty()) stateDescription = states
                    customActions = listOf(CustomAccessibilityAction(tapLabel) { onTap(); true })
                },
        ) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp)) {
                if (showName) Text(broadcast.from, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                val quiet = (if (mine) colors.onPrimaryContainer else colors.onSurfaceVariant).copy(alpha = 0.8f)
                if (broadcast.deleted) {
                    Text(stringResource(R.string.chat_deleted), style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, color = quiet)
                } else {
                    val mark = SpanStyle(background = colors.tertiaryContainer, color = colors.onTertiaryContainer)
                    Text(marked(broadcast.text, searchQuery, mark), style = MaterialTheme.typography.bodyLarge)
                }
                val time = clockTime(broadcast.atWall)
                Text(
                    if (broadcast.edited && !broadcast.deleted) stringResource(R.string.chat_edited) + " · " + time else time,
                    style = MaterialTheme.typography.labelSmall.merge(TabularNumbers),
                    color = quiet,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}
