package fairylight.sunken.dev.ui.team

import fairylight.core.PublicAlert
import fairylight.core.event.fitText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.ShownPublicAlert
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.WarningBanner
import fairylight.sunken.dev.ui.common.focusOnShow
import fairylight.sunken.dev.ui.theme.card

/** A message now showing on guest phones, with a button that asks [onRemove]. */
@Composable
internal fun GuestMessageCard(message: ShownPublicAlert, onRemove: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.card, color = MaterialTheme.colorScheme.surfaceContainer, border = feedCardBorder(urgent = false), modifier = Modifier.fillMaxWidth()) {
        // The button wraps below a message that needs the width for itself.
        FlowRow(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KindBadge(painterResource(R.drawable.ic_kind_public), urgent = false)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(message.text, style = MaterialTheme.typography.titleMedium)
                    Text(
                        clockTime(message.atWall) + " · " + stringResource(R.string.public_alert_showing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val removeLabel = stringResource(R.string.public_alert_remove_description, message.text)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = onRemove, modifier = Modifier.semantics { contentDescription = removeLabel }) {
                    Text(stringResource(R.string.public_alert_remove))
                }
            }
        }
    }
}

/** Asks before [message] disappears from every guest phone. */
@Composable
internal fun RemoveMessageDialog(message: ShownPublicAlert, onRemove: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.public_alert_remove_title)) },
        text = { Text(message.text) },
        confirmButton = { TextButton(onClick = onRemove) { Text(stringResource(R.string.public_alert_remove)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

/** Two steps on purpose: write, then confirm with the reminder that it is no evacuation. */
@Composable
internal fun PublicAlertDialog(onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (!confirming) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.public_alert_open)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    WarningBanner(stringResource(R.string.public_alert_calm))
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = fitText(it, PublicAlert.MAX_NEW_TEXT_LENGTH) },
                        label = { Text(stringResource(R.string.public_alert_label)) },
                        supportingText = { Text(stringResource(R.string.public_alert_count, text.length, PublicAlert.MAX_NEW_TEXT_LENGTH)) },
                        modifier = Modifier.fillMaxWidth().focusOnShow(),
                    )
                }
            },
            confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { confirming = true }) { Text(stringResource(R.string.action_next)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.public_alert_confirm_title)) },
            text = { Text(stringResource(R.string.public_alert_confirm_text, text.trim())) },
            confirmButton = { TextButton(onClick = { onSend(text.trim()) }) { Text(stringResource(R.string.public_alert_send)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
}
