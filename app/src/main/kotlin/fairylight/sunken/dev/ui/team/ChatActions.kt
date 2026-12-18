package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fairylight.core.team.ChatMessage
import fairylight.sunken.dev.R

/**
 * What can be done with a long-pressed chat message: reply and copy always; edit and delete only
 * for an own message still [changeable] (ChatMessage.changeableBy). Each choice closes the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatActionsSheet(
    message: ChatMessage,
    changeable: Boolean,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Fully open at once: held sideways, half the height would hide the last actions.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp)) {
            // Which message the actions are for.
            Text(
                message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            Action(painterResource(R.drawable.ic_reply), stringResource(R.string.chat_reply), onReply, onDismiss)
            Action(painterResource(R.drawable.ic_copy), stringResource(R.string.chat_copy), onCopy, onDismiss)
            if (changeable) {
                Action(rememberVectorPainter(Icons.Filled.Edit), stringResource(R.string.chat_edit), onEdit, onDismiss)
                Action(rememberVectorPainter(Icons.Filled.Delete), stringResource(R.string.chat_delete), onDelete, onDismiss, MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun Action(icon: Painter, label: String, onClick: () -> Unit, onDismiss: () -> Unit, tint: Color = Color.Unspecified) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            headlineColor = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurface else tint,
            leadingIconColor = if (tint == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else tint,
        ),
        modifier = Modifier.clickable(role = Role.Button) {
            onDismiss()
            onClick()
        },
    )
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
                onDismiss()
                onDelete()
            }) { Text(stringResource(R.string.chat_delete)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}
