package fairylight.sunken.dev.ui.team

import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.text.TextStyle
import kotlin.math.floor
import kotlin.math.ceil
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import fairylight.sunken.dev.ui.common.announces
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.content.ClipData
import android.os.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.rememberLazyListState
import fairylight.core.MessageId
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.ui.unit.dp
import fairylight.core.team.ChatMessage
import fairylight.core.team.TeamMessage
import fairylight.core.team.PinnedMessage
import fairylight.sunken.dev.ui.emoji.EmojiPickerSheet
import fairylight.sunken.dev.ui.emoji.EmojiCatalogs
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import fairylight.sunken.dev.R
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.HorizontalPager
import fairylight.sunken.dev.ui.common.rememberScreenReaderOn
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction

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
    /** The wall clock, for how long own messages can still be changed. */
    wallNow: () -> Long = System::currentTimeMillis,
    /** Shows a short message over the list's bottom (a snackbar, which screen readers announce). */
    say: suspend (String) -> Unit = {},
    /** This phone's last-used reactions, newest first, offered in the long-press popup. */
    recentReactions: List<String> = emptyList(),
    /** The messages pinned for the team, the newest pin first, taking turns in a bar above the messages. */
    pinned: List<PinnedMessage> = emptyList(),
    /** Typing in a short window: the warnings and the pins step aside for the messages. */
    cramped: Boolean = false,
) {
    val listState = rememberLazyListState()
    val chat = rememberChatState()
    val reducedMotion = LocalReducedMotion.current
    LaunchedEffect(currentMatch) {
        val index = broadcasts.indexOfFirst { it.id == currentMatch }
        if (index < 0) return@LaunchedEffect
        if (reducedMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index)
    }
    // A new newest message is keyed in below the one that was at the bottom, which the list keeps in
    // place: it is brought into view when it is the own one just sent, or when the newest was on show.
    val newest = broadcasts.firstOrNull()
    val newestBefore = remember { arrayOf(newest?.id) }
    LaunchedEffect(newest?.id) {
        val before = newestBefore[0]
        newestBefore[0] = newest?.id
        if (newest == null || before == null || newest.id == before) return@LaunchedEffect
        val sent = myMember != null && newest.member == myMember
        // Read before or after the list has laid out the new messages: the old newest at the very bottom.
        val oldNewestAt = broadcasts.indexOfFirst { it.id == before }
        val wasAtNewest = oldNewestAt > 0 && listState.firstVisibleItemScrollOffset == 0 &&
            (listState.firstVisibleItemIndex == 0 || listState.firstVisibleItemIndex == oldNewestAt)
        if (sent || wasAtNewest) {
            if (reducedMotion) listState.scrollToItem(0) else listState.animateScrollToItem(0)
        }
    }
    // The message a tapped quote or the pinned bar led to, set apart for a moment, and what it is then.
    var flashed by remember { mutableStateOf<MessageId?>(null) }
    var flashedAs by remember { mutableStateOf("") }
    LaunchedEffect(flashed) {
        if (flashed == null) return@LaunchedEffect
        delay(FLASH_MILLIS)
        flashed = null
    }
    val scope = rememberCoroutineScope()
    // What the announcer line at the list's bottom says. It falls silent before each message, so the
    // same words again are said again, and after it, so it leaves no stop for screen readers behind.
    var said by remember { mutableStateOf("") }
    val saying = remember { arrayOfNulls<Job>(1) }
    val announce = { text: String ->
        saying[0]?.cancel()
        saying[0] = scope.launch {
            said = ""
            delay(ANNOUNCE_SILENCE_MILLIS)
            said = text
            delay(ANNOUNCE_HOLD_MILLIS)
            said = ""
        }
    }
    // Messages from teammates that arrive while the chat is open are announced, as their
    // notification stays quiet then (TeamNotes); the newest one is said.
    val atOpen = remember { broadcasts.map { it.id }.toSet() }
    val arrived = broadcasts.firstOrNull { it.id !in atOpen && it.member != myMember && !it.deleted }
    val arrival = arrived?.let { stringResource(R.string.chat_announce, it.from, it.text) }.orEmpty()
    LaunchedEffect(arrived?.id) { if (arrival.isNotEmpty()) announce(arrival) }
    val you = stringResource(R.string.note_chat_me)
    val originalSaid = stringResource(R.string.chat_announce_original)
    val originalState = stringResource(R.string.chat_original)
    val pinnedSaid = stringResource(R.string.chat_announce_pinned)
    val pinnedState = stringResource(R.string.chat_pinned)
    /** Scrolls to the message [id] and sets it apart as [state], saying it with [said]. */
    val showMessage = { id: MessageId, state: String, said: String ->
        val index = broadcasts.indexOfFirst { it.id == id }
        if (index >= 0) {
            flashed = id
            flashedAs = state
            val shown = broadcasts[index]
            if (!shown.deleted) announce(said.format(if (myMember != null && shown.member == myMember) you else shown.from, shown.text))
            scope.launch { if (reducedMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index) }
        }
    }
    val showOriginal = { id: MessageId -> showMessage(id, originalState, originalSaid) }
    // Read now, off the main thread, so the emoji picker opens with every emoji at hand.
    val context = LocalContext.current
    LaunchedEffect(Unit) { EmojiCatalogs.of(context).preload() }
    val input = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(chat.replyTo) { if (chat.replyTo != null) input.requestFocus() }
    LaunchedEffect(chat.editing) { if (chat.editing != null) input.requestFocus() }
    val byId = remember(broadcasts) { broadcasts.associateBy { it.id } }
    // Read wherever Edit and Delete are offered: it moves on once when the next own message's
    // 5 minutes end, so they go away then, also for screen readers.
    var windowTick by remember { mutableIntStateOf(0) }
    val changeable = { message: ChatMessage ->
        windowTick
        message.changeableBy(myMember, wallNow())
    }
    val nextWindowEnd = remember(broadcasts, myMember, windowTick) {
        broadcasts.filter { it.changeableBy(myMember, wallNow()) }.minOfOrNull { it.atWall + TeamMessage.EDIT_WINDOW_MILLIS }
    }
    LaunchedEffect(nextWindowEnd) {
        val end = nextWindowEnd ?: return@LaunchedEffect
        while (wallNow() <= end) delay(end - wallNow() + 1)
        windowTick++
    }
    val startEdit = { message: ChatMessage -> chat.startEdit(message, myMember, wallNow()) }
    val askDelete = { message: ChatMessage -> chat.askDelete(message, myMember, wallNow()) }
    val tooLate = stringResource(R.string.chat_change_too_late)
    val handOver: (ChatOutgoing?) -> Unit = { outgoing ->
        when (outgoing) {
            is ChatOutgoing.Message -> if (outgoing.replyTo == null) actions.broadcast(outgoing.text) else actions.reply(outgoing.text, outgoing.replyTo)
            is ChatOutgoing.Edit -> scope.launch {
                if (!actions.editBroadcast(outgoing.id, outgoing.text)) {
                    chat.refused(outgoing.text)
                    say(tooLate)
                }
            }
            is ChatOutgoing.Delete -> scope.launch { if (!actions.deleteBroadcast(outgoing.id)) say(tooLate) }
            ChatOutgoing.TooLate -> scope.launch { say(tooLate) }
            null -> {}
        }
    }
    val send: () -> Unit = { handOver(chat.send(byId, myMember, wallNow())) }
    val clipboard = LocalClipboard.current
    val copyLabel = stringResource(R.string.chat_copy_label)
    val copied = stringResource(R.string.chat_copied)
    val myReaction = { message: ChatMessage -> message.reactions.firstOrNull { myMember != null && it.member == myMember }?.emoji }
    val popupFor = { message: ChatMessage, mine: Boolean ->
        @Composable {
            ChatMessagePopup(
                alignEnd = mine,
                changeable = changeable(message),
                pinned = pinned.any { it.id == message.id },
                recent = recentReactions,
                myReaction = myReaction(message),
                onReply = { chat.startReply(message.id) },
                onCopy = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(copyLabel, message.text)))
                        // From Android 13 the system shows what was copied itself.
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) say(copied)
                    }
                },
                onPin = { actions.pin(message.id, pinned.none { it.id == message.id }) },
                onEdit = { startEdit(message) },
                onDelete = { askDelete(message) },
                onReact = { actions.react(message.id, it) },
                onMoreReactions = { chat.pickReaction(message.id) },
                onDismiss = chat::closeActions,
            )
        }
    }
    // Also once its last reaction is taken back, so the list slides away instead of vanishing.
    chat.showingReactions?.let { byId[it] }?.takeUnless { it.deleted }?.let { message ->
        ReactionsSheet(message.reactions, myMember, onTakeBack = { actions.react(message.id, null) }, onDismiss = chat::hideReactions)
    }
    chat.pickingReaction?.let { byId[it] }?.takeUnless { it.deleted }?.let { message ->
        EmojiPickerSheet(
            title = stringResource(R.string.chat_react_pick),
            // The sheet slides away by itself, then ends the picking (onDismiss).
            onPick = { emoji ->
                actions.react(message.id, emoji.takeUnless { it == myReaction(message) })
            },
            onDismiss = chat::endPicking,
        )
    }
    if (chat.deleting != null) {
        ChatDeleteDialog(onDelete = { handOver(chat.confirmDelete(byId, myMember, wallNow())) }, onDismiss = chat::cancelDelete)
    }
    // The keyboard inset is applied during layout, frame by frame with the keyboard animation, without recomposing the chat.
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
    // Cramped, the warnings stay at no height, so their live region is there for a new one.
    val warningsMax = if (cramped) 0.dp else maxHeight * WARNINGS_MAX_SHARE
    Column(Modifier.fillMaxSize()) {
        // Above the list, not in it, so they stay while the messages scroll; many large ones scroll
        // on their own, so the messages keep most of the room.
        Box(Modifier.fillMaxWidth().heightIn(max = warningsMax).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            top(Modifier.padding(top = 8.dp))
        }
        val pinnedMessages = pinned.mapNotNull { byId[it.id]?.takeUnless(ChatMessage::deleted) }
        // Kept here, not in the bar: the pin on show stays while the bar steps aside for typing.
        val pinPager = rememberPinPager(pinnedMessages.size)
        if (pinnedMessages.isNotEmpty() && !cramped) {
            PinnedBar(
                pinPager,
                pinnedMessages,
                myMember,
                // Moving text is hard to follow with reduced motion and cannot be read by touch with a screen reader.
                rotates = !reducedMotion && !rememberScreenReaderOn(),
                onShow = { message -> showMessage(message.id, pinnedState, pinnedSaid) },
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // Newest first, drawn from the bottom up, so the chat opens at the latest message.
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                // Bottom: a short chat sits on the input, as the newest message always does.
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
            ) {
                itemsIndexed(broadcasts, key = { _, it -> it.id.value }) { index, broadcast ->
                    val mine = myMember != null && broadcast.member == myMember
                    val older = broadcasts.getOrNull(index + 1)
                    val firstOfRun = older == null || older.member != broadcast.member || older.from != broadcast.from
                    val canChange = changeable(broadcast)
                    val acting = chat.acting == broadcast.id && !broadcast.deleted
                    val quote = broadcast.replyTo?.let { id ->
                        val quoted = byId[id]
                        Quote(quoted, mine = quoted != null && myMember != null && quoted.member == myMember)
                    }
                    ChatBubble(
                        broadcast, mine, showName = !mine && firstOfRun,
                        quote = quote,
                        searchQuery = searchQuery, currentMatch = broadcast.id == currentMatch,
                        highlighted = broadcast.member == chat.highlightedMember,
                        flashed = flashedAs.takeIf { broadcast.id == flashed },
                        onTap = { chat.toggleHighlight(broadcast.member) },
                        onReply = { chat.startReply(broadcast.id) },
                        onShowOriginal = { broadcast.replyTo?.let(showOriginal) },
                        onLongPress = {
                            // Holding a message ends typing, so the keyboard stays closed once the popup goes.
                            focusManager.clearFocus()
                            chat.openActions(broadcast.id)
                        }.takeUnless { broadcast.deleted },
                        onEdit = { startEdit(broadcast) }.takeIf { canChange },
                        onDelete = { askDelete(broadcast) }.takeIf { canChange },
                        modifier = Modifier.padding(top = if (firstOfRun) 6.dp else 0.dp),
                        selected = acting,
                        popup = popupFor(broadcast, mine).takeIf { acting },
                        onShowReactions = { chat.showReactions(broadcast.id) },
                        pinned = pinned.any { it.id == broadcast.id },
                    )
                }
            }
            if (broadcasts.isEmpty()) {
                // Centred in the room below the warnings while it fits; with large text it scrolls.
                // Drawn over the empty list, so screen readers find it: what a later sibling covers is hidden from them.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val room = maxHeight
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = room), verticalArrangement = Arrangement.Center) {
                        EmptyState(painterResource(R.drawable.ic_tab_chat), stringResource(R.string.chat_empty))
                    }
                }
            }
            // The announcer line, at the list's bottom edge, so the list itself is no live region.
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).announces(said))
            // The undo offer sits over the list's bottom, above the input, never over it.
            Box(Modifier.align(Alignment.BottomCenter)) { snackbar() }
        }
        StickyBar(atScreenBottom = false) {
        Column {
        chat.replyTo?.let { answered ->
            val quoted = byId[answered]
            ReplyBar(Quote(quoted, mine = quoted != null && myMember != null && quoted.member == myMember), onCancel = chat::cancelReply)
        }
        chat.editing?.let { byId[it] }?.let { edited -> EditBar(edited, onCancel = chat::endEdit) }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChatInput(chat.draft, onChange = chat::type, modifier = Modifier.weight(1f).focusRequester(input))
            FilledIconButton(onClick = send, enabled = chat.draft.isNotBlank()) {
                if (chat.editing != null) {
                    Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.chat_edit_save))
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.team_broadcast_send))
                }
            }
        }
        }
        }
    }
    }
}

/** The message field: one line is as high as a button, so the bar is as high as the one on Alerts; it grows up to four lines. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatInput(text: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface)
    val buttonLabel = MaterialTheme.typography.labelLarge
    val (height, padding) = with(LocalDensity.current) {
        // In proportion to the letters, as text is laid out: large text scales a bigger sp value less than a smaller one.
        fun line(style: TextStyle) = ceil(style.fontSize.toPx() * (style.lineHeight.value / style.fontSize.value))
        val height = maxOf(LEAST_INPUT_HEIGHT.toPx(), line(buttonLabel) + ButtonDefaults.ContentPadding.run { calculateTopPadding() + calculateBottomPadding() }.toPx())
        // Whole pixels, rounded down: the field's least height makes up for the rest.
        height.toDp() to floor((height - maxOf(line(style), LEAST_LINE_HEIGHT.toPx())) / 2).toDp()
    }
    val interactions = remember { MutableInteractionSource() }
    BasicTextField(
        value = text,
        onValueChange = onChange,
        textStyle = style,
        maxLines = 4,
        cursorBrush = SolidColor(scheme.primary),
        interactionSource = interactions,
        modifier = modifier.heightIn(min = height),
        decorationBox = { field ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = text,
                innerTextField = {
                    Box(contentAlignment = Alignment.CenterStart) {
                        // Stays once text is typed, undrawn, so screen readers still hear what the field is for.
                        Text(
                            stringResource(R.string.team_broadcast_label),
                            style = style,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.drawWithContent { if (text.isEmpty()) drawContent() },
                        )
                        field()
                    }
                },
                enabled = true,
                singleLine = false,
                visualTransformation = VisualTransformation.None,
                interactionSource = interactions,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = padding.coerceAtLeast(4.dp)),
                container = { OutlinedTextFieldDefaults.Container(enabled = true, isError = false, interactionSource = interactions, shape = RoundedCornerShape(24.dp)) },
            )
        },
    )
}

/** A button's touch area. */
private val LEAST_INPUT_HEIGHT = 48.dp

/** Material's text fields keep this much for a line, however small the text. */
private val LEAST_LINE_HEIGHT = 24.dp

/**
 * How long the announcer line stays silent before a message: well beyond the 100 ms over which
 * Compose gathers semantics changes into one, so screen readers notice the silence.
 */
private const val ANNOUNCE_SILENCE_MILLIS = 500L

/** How long the announcer line holds a message: long enough for screen readers to pick it up. */
private const val ANNOUNCE_HOLD_MILLIS = 2_000L

/** At most this share of the chat's height goes to warnings. */
private const val WARNINGS_MAX_SHARE = 0.4f

/** How long the message a tapped quote leads to stays set apart. */
private const val FLASH_MILLIS = 1_500L

/**
 * Above the messages: the ones pinned for the team, one at a time with its sender above its start, a
 * carousel swiped left and right in a loop. They take turns every [PIN_TURN_MILLIS] when [rotates], never while
 * one is being swiped; screen readers step on with an action. A tap leads to the one on show.
 */
@Composable
private fun PinnedBar(pager: PagerState, messages: List<ChatMessage>, myMember: Long?, rotates: Boolean, onShow: (ChatMessage) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val reducedMotion = LocalReducedMotion.current
    val count = messages.size
    val scope = rememberCoroutineScope()
    val index = pager.currentPage % count
    val next = {
        val target = pager.currentPage + 1
        scope.launch { if (reducedMotion) pager.scrollToPage(target) else pager.animateScrollToPage(target) }
    }
    LaunchedEffect(pager, count, rotates) {
        if (!rotates || count < 2) return@LaunchedEffect
        val scrolling = snapshotFlow { pager.isScrollInProgress }
        while (true) {
            scrolling.first { !it }
            // A swipe, or a finger holding the pins, starts the wait again once it has settled.
            val swiped = withTimeoutOrNull(PIN_TURN_MILLIS) { scrolling.first { it } }
            // In a job of its own: a swipe that cuts a turn short ends that turn, not the turns to come.
            if (swiped == null) launch { pager.animateScrollToPage(pager.currentPage + 1) }.join()
        }
    }
    val you = stringResource(R.string.note_chat_me)
    val senders = messages.map { message -> if (myMember != null && message.member == myMember) you else message.from }
    val label = if (count > 1) stringResource(R.string.chat_pinned_count, index + 1, count) else stringResource(R.string.chat_pinned)
    val nextLabel = stringResource(R.string.chat_pinned_next)
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHigh)
            // The accent edge, drawn: the carousel inside cannot be measured for an edge of its height.
            .drawBehind { drawRect(colors.primary, size = Size(ACCENT_EDGE.toPx(), size.height)) }
            .clickable(onClickLabel = stringResource(R.string.chat_pinned_show)) { onShow(messages[index]) }
            .semantics(mergeDescendants = true) {
                if (count > 1) customActions = listOf(CustomAccessibilityAction(nextLabel) { next(); true })
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_pin_filled), contentDescription = null, tint = colors.primary, modifier = Modifier.padding(start = ACCENT_EDGE + 12.dp).size(18.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.primary)
            Box(Modifier.fillMaxWidth()) {
                // Every pin, unseen, so the carousel takes the tallest one's height and keeps it while they turn.
                messages.forEachIndexed { pin, message -> PinLines(senders[pin], message.text, read = false, Modifier.alpha(0f)) }
                HorizontalPager(pager, Modifier.matchParentSize(), verticalAlignment = Alignment.Top) { page ->
                    // Only the one on show is read: the bar is one stop for screen readers.
                    val pin = page % count
                    PinLines(senders[pin], messages[pin].text, read = page == pager.currentPage)
                }
            }
        }
    }
}

/**
 * A pinned message as the pinned bar shows it: its [sender] on a line of its own, named as in the
 * chat bubbles, then up to [PIN_LINES] lines of its [text], then an ellipsis. Unless [read], both
 * texts are left out of the semantics.
 */
@Composable
private fun PinLines(sender: String, text: String, read: Boolean, modifier: Modifier = Modifier) {
    val textModifier = if (read) Modifier else Modifier.clearAndSetSemantics {}
    Column(modifier.fillMaxWidth()) {
        Text(sender, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = textModifier)
        Text(text, style = MaterialTheme.typography.bodySmall, maxLines = PIN_LINES, overflow = TextOverflow.Ellipsis, modifier = textModifier)
    }
}

/**
 * The pinned carousel's place for [count] pins. A loop: many laps of the pins, starting in the middle at the
 * newest, so swiping past either end goes on. A fresh state for every number of pins: a state keeps its
 * page, and a single pin's page is the very start.
 */
@Composable
private fun rememberPinPager(count: Int): PagerState =
    key(count) { rememberPagerState(initialPage = PIN_LAPS / 2 * count) { if (count > 1) count * PIN_LAPS else 1 } }

/** The coloured edge at the start of the pinned bar, as on the reply and edit bars. */
private val ACCENT_EDGE = 4.dp

/** At most this many lines of a pinned message are shown. */
private const val PIN_LINES = 2

/** How long each pinned message stays on show before the next takes its turn. */
private const val PIN_TURN_MILLIS = 4_000L

/** Laps of the pinned carousel: far more than anyone swipes through, so it never reaches an end. */
private const val PIN_LAPS = 1_000

/** Above the input while editing an own message: what it said, and a way to keep it as it was. */
@Composable
private fun EditBar(message: ChatMessage, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).height(IntrinsicSize.Min).clip(RoundedCornerShape(12.dp)).background(colors.surfaceContainerHighest),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(colors.primary))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp).semantics(mergeDescendants = true) {}) {
            Text(stringResource(R.string.chat_editing), style = MaterialTheme.typography.labelMedium, color = colors.primary)
            Text(message.text, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onCancel) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.chat_edit_cancel))
        }
    }
}

/** Above the input while answering a message: whom and what, and a way to call the reply off. */
@Composable
private fun ReplyBar(quote: Quote, onCancel: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val message = quote.message
    val said = when {
        message == null -> stringResource(R.string.chat_quote_missing)
        message.deleted -> stringResource(R.string.chat_quote_deleted)
        else -> message.text
    }
    val description = if (quote.mine) stringResource(R.string.chat_replying_mine, said) else stringResource(R.string.chat_replying, message?.from.orEmpty(), said)
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).height(IntrinsicSize.Min).clip(RoundedCornerShape(12.dp)).background(colors.surfaceContainerHighest),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(colors.primary))
        QuoteLines(quote, Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp).clearAndSetSemantics { contentDescription = description })
        IconButton(onClick = onCancel) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.chat_reply_cancel))
        }
    }
}

