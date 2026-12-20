package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import fairylight.sunken.dev.ui.emoji.emojiSize
import fairylight.core.team.Reaction
import fairylight.sunken.dev.R

/**
 * Where the long-press popup goes, in window pixels. Where it fits beside [anchor] (the held message),
 * on the side towards the middle, it sits there [gap] away, centred on the message's row, so it covers
 * no other message (a phone held sideways). Otherwise [gap] above the message, or below it when it would
 * reach above [top], lined up with the message's right edge when [atEnd], its left edge otherwise.
 * Always inside [window] and below [top].
 */
internal fun popupPosition(anchor: IntRect, popup: IntSize, window: IntSize, gap: Int, top: Int, atEnd: Boolean): IntOffset {
    val besideX = if (atEnd) anchor.left - gap - popup.width else anchor.right + gap
    val fitsBeside = besideX >= 0 && besideX + popup.width <= window.width
    val x = when {
        fitsBeside -> besideX
        atEnd -> anchor.right - popup.width
        else -> anchor.left
    }
    val above = anchor.top - gap - popup.height
    val y = when {
        fitsBeside -> maxOf(top, anchor.center.y - popup.height / 2)
        above >= top -> above
        else -> anchor.bottom + gap
    }
    return IntOffset(x.coerceIn(0, maxOf(0, window.width - popup.width)), y.coerceIn(0, maxOf(0, window.height - popup.height)))
}

/**
 * The long-press popup over a chat message: one row with Reply, Copy and Pin, Edit and Delete while the
 * message is [changeable] (ChatMessage.changeableBy), then this phone's [recent] reactions and a
 * way to every emoji. A phone too narrow for one row gets the emojis in a second. [myReaction]
 * chosen again takes it back. Each choice closes the popup, as do a tap outside and Back. Placed
 * inside the message, which it then sits over; [alignEnd] for an own message.
 */
@Composable
internal fun ChatMessagePopup(
    alignEnd: Boolean,
    changeable: Boolean,
    /** The message is the one pinned for the team: offers Unpin instead of Pin. */
    pinned: Boolean,
    recent: List<String>,
    myReaction: String?,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    /** Pins the message for the team, or unpins it when [pinned]. */
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    /** The emoji to react with, or null to take [myReaction] back. */
    onReact: (String?) -> Unit,
    onMoreReactions: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val gap = with(density) { POPUP_GAP.roundToPx() }
    val top = WindowInsets.statusBars.getTop(density)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val placement = remember(gap, top, alignEnd, rtl) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
                popupPosition(anchorBounds, popupContentSize, windowSize, gap, top, atEnd = alignEnd != rtl)
        }
    }
    val choose = { action: () -> Unit ->
        onDismiss()
        action()
    }
    Popup(popupPositionProvider = placement, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Surface(shape = RoundedCornerShape(POPUP_CORNER), color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 6.dp) {
            FlowRow(Modifier.padding(POPUP_PADDING), horizontalArrangement = Arrangement.spacedBy(POPUP_PADDING)) {
                Row {
                    PopupAction(painterResource(R.drawable.ic_reply), stringResource(R.string.chat_reply)) { choose(onReply) }
                    PopupAction(painterResource(R.drawable.ic_copy), stringResource(R.string.chat_copy)) { choose(onCopy) }
                    if (pinned) {
                        PopupAction(painterResource(R.drawable.ic_pin_filled), stringResource(R.string.chat_unpin)) { choose(onPin) }
                    } else {
                        PopupAction(painterResource(R.drawable.ic_pin), stringResource(R.string.chat_pin)) { choose(onPin) }
                    }
                    if (changeable) {
                        PopupAction(rememberVectorPainter(Icons.Filled.Edit), stringResource(R.string.chat_edit)) { choose(onEdit) }
                        PopupAction(rememberVectorPainter(Icons.Filled.Delete), stringResource(R.string.chat_delete)) { choose(onDelete) }
                    }
                }
                Row {
                    recent.forEach { emoji ->
                        val mine = emoji == myReaction
                        EmojiButton(emoji, mine) { choose { onReact(if (mine) null else emoji) } }
                    }
                    PopupAction(rememberVectorPainter(Icons.Filled.Add), stringResource(R.string.chat_react_more)) { choose(onMoreReactions) }
                }
            }
        }
    }
}

@Composable
private fun PopupAction(icon: Painter, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(POPUP_BUTTON).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(POPUP_ICON))
    }
}

/** One reaction to choose; [mine]: this phone's current one, set apart, and choosing it takes it back. */
@Composable
private fun EmojiButton(emoji: String, mine: Boolean, onClick: () -> Unit) {
    val label = if (mine) stringResource(R.string.chat_react_take_back, emoji) else stringResource(R.string.chat_react_with, emoji)
    Box(
        Modifier.size(POPUP_BUTTON)
            .clip(CircleShape)
            .then(if (mine) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                if (mine) selected = true
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = emojiSize(POPUP_ICON), modifier = Modifier.clearAndSetSemantics {})
    }
}

/** Who reacted to a message with what, oldest first; this phone's own reaction can be taken back here, which slides the list away. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReactionsSheet(reactions: List<Reaction>, myMember: Long?, onTakeBack: () -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var takenBack by remember { mutableStateOf(false) }
    // Emptied by a teammate taking back the last reaction: the list slides away by itself.
    LaunchedEffect(reactions.isEmpty()) {
        if (reactions.isEmpty() && !takenBack) {
            sheet.hide()
            onDismiss()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
            Text(
                stringResource(R.string.chat_reactions_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() },
            )
            reactions.forEach { reaction ->
                val mine = myMember != null && reaction.member == myMember
                ListItem(
                    headlineContent = { Text(if (mine) stringResource(R.string.note_chat_me) else reaction.name) },
                    leadingContent = { Text(reaction.emoji, fontSize = emojiSize(24.dp)) },
                    trailingContent = if (mine) {
                        {
                            TextButton(onClick = {
                                // Taken back at once; the list slides away like when swiped down.
                                if (!takenBack) {
                                    takenBack = true
                                    onTakeBack()
                                    scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
                                }
                            }) { Text(stringResource(R.string.chat_reaction_take_back)) }
                        }
                    } else {
                        null
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}

/** Deleting reaches every team phone and cannot be taken back, so it is confirmed first. */
@Composable
internal fun ChatDeleteDialog(onDelete: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.chat_delete_title)) },
        text = { Text(stringResource(R.string.chat_delete_text)) },
        confirmButton = {
            TextButton(onClick = {
                onDelete()
                onDismiss()
            }) { Text(stringResource(R.string.chat_delete)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

/** Between the popup and the message it is for. */
private val POPUP_GAP = 8.dp

/**
 * The popup's buttons: smaller than Material's 48 dp so the row stays compact, still well above
 * the 24 dp minimum target of WCAG 2.2 (2.5.8).
 */
private val POPUP_BUTTON = 40.dp
private val POPUP_ICON = 20.dp
private val POPUP_PADDING = 3.dp
private val POPUP_CORNER = 25.dp

