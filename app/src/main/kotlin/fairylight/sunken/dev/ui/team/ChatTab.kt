package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.keyboardLift

/**
 * The team chat, laid out like a messenger: newest at the bottom, own messages on the right,
 * others on the left with the sender's name, the time small under each text. The input sits at
 * the bottom and rises with the keyboard, taking the list with it.
 */
@Composable
internal fun ChatTab(ui: TeamUi, actions: TeamActions) {
    var message by rememberSaveable { mutableStateOf("") }
    val density = LocalDensity.current
    val imeHeight = WindowInsets.ime.getBottom(density).toFloat()
    val windowHeight = LocalView.current.rootView.height.toFloat()
    var bottom by remember { mutableFloatStateOf(0f) }
    val lift = with(density) { keyboardLift(bottom, windowHeight, imeHeight, gap = 0f).toDp() }
    val send = {
        if (message.isNotBlank()) {
            actions.broadcast(message)
            message = ""
        }
    }
    Column(Modifier.fillMaxSize().onGloballyPositioned { bottom = it.boundsInWindow().bottom }.padding(bottom = lift)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (ui.broadcasts.isEmpty()) {
                Text(
                    stringResource(R.string.chat_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            }
            // Newest first, drawn from the bottom up, so the chat opens at the latest message.
            LazyColumn(
                Modifier.fillMaxSize(),
                reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(ui.broadcasts, key = { _, it -> it.id.value }) { index, broadcast ->
                    val mine = ui.myMember != null && broadcast.member == ui.myMember
                    val older = ui.broadcasts.getOrNull(index + 1)
                    val firstOfRun = older == null || older.member != broadcast.member || older.from != broadcast.from
                    ChatBubble(broadcast, mine, showName = !mine && firstOfRun, modifier = Modifier.padding(top = if (firstOfRun) 6.dp else 0.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = message,
                onValueChange = { message = it.take(TeamMessage.MAX_BROADCAST_LENGTH) },
                placeholder = { Text(stringResource(R.string.team_broadcast_label)) },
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

@Composable
private fun ChatBubble(broadcast: TeamMessage.Broadcast, mine: Boolean, showName: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // The corner nearest the sender's side stays sharp, like a speech bubble's tail.
    val shape = if (mine) RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp) else RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
    Box(modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
        Surface(
            shape = shape,
            color = if (mine) colors.primaryContainer else colors.surfaceContainerHigh,
            contentColor = if (mine) colors.onPrimaryContainer else colors.onSurface,
            modifier = Modifier.widthIn(max = 300.dp).semantics(mergeDescendants = true) {},
        ) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp)) {
                if (showName) Text(broadcast.from, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                Text(broadcast.text, style = MaterialTheme.typography.bodyLarge)
                Text(
                    clockTime(broadcast.atWall),
                    style = MaterialTheme.typography.labelSmall.merge(TabularNumbers),
                    color = (if (mine) colors.onPrimaryContainer else colors.onSurfaceVariant).copy(alpha = 0.8f),
                    modifier = Modifier.align(Alignment.End),
                )
            }
        }
    }
}
