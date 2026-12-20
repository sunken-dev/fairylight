package fairylight.sunken.dev.ui.team

import androidx.compose.animation.core.animate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import fairylight.core.team.ChatMessage
import fairylight.core.team.Reaction
import fairylight.sunken.dev.ui.emoji.emojiSize
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** The message a reply answers, as its bubble quotes it; [message] null: not on this phone. */
internal data class Quote(val message: ChatMessage?, val mine: Boolean)

/**
 * One chat message. A tap sets apart all messages of its sender ([onTap]); a swipe towards the
 * middle answers it ([onReply]), with a tick once far enough; a reply shows the message it
 * answers above its own text, and a tap on that quote leads to it ([onShowOriginal]). A long press
 * opens its actions ([onLongPress]); screen readers get each action on its own.
 */
@Composable
internal fun ChatBubble(
    broadcast: ChatMessage,
    mine: Boolean,
    showName: Boolean,
    quote: Quote?,
    searchQuery: String?,
    currentMatch: Boolean,
    highlighted: Boolean,
    /** Set apart for a moment as the message a tapped quote or the pinned bar leads to, saying this to screen readers; null otherwise. */
    flashed: String?,
    onTap: () -> Unit,
    onReply: () -> Unit,
    onShowOriginal: () -> Unit,
    /** Opens the message's actions; null when it has none (a deleted message). */
    onLongPress: (() -> Unit)?,
    /** Null unless this phone may still change the message (ChatMessage.changeableBy). */
    onEdit: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Set apart while its long-press popup is open. */
    selected: Boolean = false,
    /** The long-press popup, placed inside the message so it sits over it. */
    popup: (@Composable () -> Unit)? = null,
    /** Lists who reacted ([ChatMessage.reactions]). */
    onShowReactions: () -> Unit = {},
    /** The message pinned for the team: a little pin by its time. */
    pinned: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val sender = if (mine) stringResource(R.string.note_chat_me) else broadcast.from
    val states = listOfNotNull(
        stringResource(R.string.chat_pinned_state).takeIf { pinned },
        stringResource(R.string.chat_search_current).takeIf { currentMatch },
        stringResource(R.string.chat_highlighted).takeIf { highlighted },
        flashed,
    ).joinToString(", ")
    val tapLabel = when {
        highlighted -> stringResource(R.string.chat_highlight_stop)
        mine -> stringResource(R.string.chat_highlight_mine)
        else -> stringResource(R.string.chat_highlight, broadcast.from)
    }
    val replyLabel = stringResource(R.string.chat_reply)
    val originalLabel = stringResource(R.string.chat_show_original)
    val actionsLabel = stringResource(R.string.chat_show_actions)
    val editLabel = stringResource(R.string.chat_edit)
    val deleteLabel = stringResource(R.string.chat_delete)
    val currentOnReply by rememberUpdatedState(onReply)
    val reducedMotion by rememberUpdatedState(LocalReducedMotion.current)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // How far the bubble is pulled towards the middle, in px; a reply once past the threshold.
    var pull by remember { mutableFloatStateOf(0f) }
    val threshold = with(LocalDensity.current) { REPLY_SWIPE.toPx() }
    val towardsMiddle = if (mine != (LocalLayoutDirection.current == LayoutDirection.Rtl)) -1f else 1f
    val swipe = if (broadcast.deleted) Modifier else Modifier.pointerInput(towardsMiddle, threshold) {
        var armed = false
        var settling: Job? = null
        val settle = {
            settling = scope.launch { if (reducedMotion) pull = 0f else animate(pull, 0f) { value, _ -> pull = value } }
        }
        val follow = { change: PointerInputChange, amount: Float ->
            // The whole pull is the bubble's, also past its furthest point, so the tabs never turn with it.
            change.consume()
            pull = (pull + amount * towardsMiddle).coerceIn(0f, threshold * MAX_PULL)
            if (!armed && pull >= threshold) {
                armed = true
                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            } else if (pull < threshold) {
                armed = false
            }
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // Only a pull towards the middle is the bubble's; the other way is left to the team tabs, which turn with it.
            var overSlop = 0f
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                if (over * towardsMiddle > 0) {
                    change.consume()
                    overSlop = over
                }
            } ?: return@awaitEachGesture
            settling?.cancel()
            armed = false
            follow(start, overSlop)
            val ended = horizontalDrag(start.id) { follow(it, it.positionChange().x) }
            if (ended && armed) currentOnReply()
            settle()
        }
    }
    // The corner nearest the sender's side stays sharp, like a speech bubble's tail.
    val shape = if (mine) RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
    val heldTint = colors.onSurface.copy(alpha = HELD_TINT)
    Box(modifier.fillMaxWidth().then(swipe), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        // Comes out from under the bubble as it is pulled.
        Icon(
            painterResource(R.drawable.ic_reply),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.padding(horizontal = 8.dp).size(24.dp).graphicsLayer { alpha = (pull / threshold).coerceIn(0f, 1f) },
        )
        Column(
            Modifier.offset { IntOffset((pull * towardsMiddle).roundToInt(), 0) },
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
        Surface(
            shape = shape,
            color = when {
                flashed != null -> colors.tertiaryContainer
                mine -> colors.primaryContainer
                else -> colors.surfaceContainerHigh
            },
            contentColor = when {
                flashed != null -> colors.onTertiaryContainer
                mine -> colors.onPrimaryContainer
                else -> colors.onSurface
            },
            // The border is the current search match's alone; a highlighted sender gets an accent edge instead.
            border = if (currentMatch) BorderStroke(2.dp, colors.primary) else null,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(shape)
                .drawWithContent {
                    drawContent()
                    if (selected) drawRect(heldTint)
                }
                .combinedClickable(onClickLabel = tapLabel, onClick = onTap, onLongClickLabel = actionsLabel.takeIf { onLongPress != null }, onLongClick = onLongPress)
                .semantics(mergeDescendants = true) {
                    if (selected) this.selected = true
                    if (states.isNotEmpty()) stateDescription = states
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(replyLabel) { onReply(); true }.takeUnless { broadcast.deleted },
                        CustomAccessibilityAction(originalLabel) { onShowOriginal(); true }.takeIf { quote?.message != null },
                        onEdit?.let { CustomAccessibilityAction(editLabel) { it(); true } },
                        onDelete?.let { CustomAccessibilityAction(deleteLabel) { it(); true } },
                        CustomAccessibilityAction(tapLabel) { onTap(); true },
                    )
                },
        ) {
            Row(Modifier.height(IntrinsicSize.Min)) {
                if (highlighted) Box(Modifier.width(HIGHLIGHT_EDGE).fillMaxHeight().background(colors.tertiary))
                // The edge takes the place of some padding, so the text stays where it was.
                Column(Modifier.padding(start = if (highlighted) BUBBLE_PADDING - HIGHLIGHT_EDGE else BUBBLE_PADDING, end = BUBBLE_PADDING, top = 10.dp, bottom = 8.dp)) {
                    if (showName) {
                        Text(broadcast.from, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    } else {
                        // Not on show, but read: screen readers say who wrote each message.
                        Box(Modifier.semantics { text = AnnotatedString(sender) })
                    }
                    if (quote != null) QuoteInBubble(quote, mine, onShowOriginal)
                    val quiet = (if (mine) colors.onPrimaryContainer else colors.onSurfaceVariant).copy(alpha = 0.8f)
                    if (broadcast.deleted) {
                        Text(stringResource(R.string.chat_deleted), style = MaterialTheme.typography.bodyLarge, fontStyle = FontStyle.Italic, color = quiet)
                    } else {
                        // Light with dark text, so a match stands out on every bubble colour.
                        val mark = SpanStyle(background = colors.primary, color = colors.onPrimary)
                        Text(marked(broadcast.text, searchQuery, mark), style = MaterialTheme.typography.bodyLarge)
                    }
                    val time = clockTime(broadcast.atWall)
                    Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                        if (pinned) {
                            Icon(
                                painterResource(R.drawable.ic_pin_filled),
                                contentDescription = null,
                                tint = quiet,
                                modifier = Modifier.padding(end = 4.dp).size(12.dp).testTag(PINNED_MARK),
                            )
                        }
                        Text(
                            if (broadcast.edited && !broadcast.deleted) stringResource(R.string.chat_edited) + " · " + time else time,
                            style = MaterialTheme.typography.labelSmall.merge(TabularNumbers),
                            color = quiet,
                        )
                    }
                }
            }
            popup?.invoke()
        }
        if (!broadcast.deleted && broadcast.reactions.isNotEmpty()) {
            ReactionsPill(broadcast.reactions, onShowReactions, Modifier.padding(horizontal = 8.dp).offset(y = (-4).dp))
        }
        }
    }
}

/**
 * The reactions under a message: each emoji once, the most chosen first, with its count when more
 * than one chose it. A tap lists who reacted.
 */
@Composable
private fun ReactionsPill(reactions: List<Reaction>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val counted = reactions.groupBy { it.emoji }.map { (emoji, each) -> emoji to each.size }.sortedByDescending { it.second }
    val shown = counted.joinToString("  ") { (emoji, count) -> if (count > 1) "$emoji $count" else emoji }
    val description = stringResource(R.string.chat_reactions, counted.joinToString(", ") { (emoji, count) -> "$emoji $count" })
    val showLabel = stringResource(R.string.chat_reactions_show)
    val pillShape = RoundedCornerShape(12.dp)
    Surface(
        shape = pillShape,
        color = colors.surfaceContainerHighest,
        border = BorderStroke(1.dp, colors.surface),
        modifier = modifier
            .clip(pillShape)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick(label = showLabel) {
                    onClick()
                    true
                }
            },
    ) {
        Text(
            shown,
            style = MaterialTheme.typography.labelLarge.merge(TabularNumbers),
            fontSize = emojiSize(14.dp),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/** The answered message above a reply's text: a coloured edge, its sender and the start of its text. */
@Composable
private fun QuoteInBubble(quote: Quote, inOwnBubble: Boolean, onShowOriginal: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tint = if (inOwnBubble) colors.onPrimaryContainer else colors.onSurface
    Row(
        Modifier.padding(top = 2.dp, bottom = 4.dp)
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(8.dp))
            .background(tint.copy(alpha = 0.08f))
            // The tap is the bubble's custom action for screen readers, so the quote stays part of the bubble's text.
            .pointerInput(quote.message != null) { if (quote.message != null) detectTapGestures(onTap = { onShowOriginal() }) },
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(colors.primary))
        QuoteLines(quote, Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

/** Who wrote the quoted message and how it starts; "deleted" or "earlier message" when its text is gone. */
@Composable
internal fun QuoteLines(quote: Quote, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val message = quote.message
    Column(modifier) {
        if (message != null) {
            Text(
                if (quote.mine) stringResource(R.string.note_chat_me) else message.from,
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            when {
                message == null -> stringResource(R.string.chat_quote_missing)
                message.deleted -> stringResource(R.string.chat_quote_deleted)
                else -> message.text
            },
            style = MaterialTheme.typography.bodySmall,
            fontStyle = if (message == null || message.deleted) FontStyle.Italic else FontStyle.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Tags the pin by the time of the pinned message. */
internal const val PINNED_MARK = "pinned-mark"

/** Laid over a message while its popup is open. */
private const val HELD_TINT = 0.16f

/** Between a message's edge and its text, at the sides. */
private val BUBBLE_PADDING = 14.dp

/** The accent edge at the start of a highlighted sender's messages. */
private val HIGHLIGHT_EDGE = 4.dp

/** How far a message is pulled before letting go answers it. */
private val REPLY_SWIPE = 64.dp

/** How far past [REPLY_SWIPE] a message follows the finger. */
private const val MAX_PULL = 1.4f
