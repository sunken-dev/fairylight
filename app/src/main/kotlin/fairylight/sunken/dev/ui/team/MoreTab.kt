package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.focusOnShow
import fairylight.sunken.dev.ui.common.BigButton
import fairylight.sunken.dev.ui.common.CenteredColumn
import fairylight.sunken.dev.ui.organizer.identityLabel
import fairylight.sunken.dev.ui.guest.GuestStatusCard
import fairylight.sunken.dev.ui.guest.StatusTone
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun MoreTab(team: TeamCode, ui: TeamUi, actions: TeamActions, onShowCodes: () -> Unit) {
    val event = team.event
    var composing by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf<Long?>(null) }
    val expiry = Instant.ofEpochMilli(event.expiresAtMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
    val zonesLabel = stringResource(R.string.organizer_zones) + ": " + event.zones.joinToString()
    // Top-aligned: the event and tools stay put, and the messages on guest phones scroll in the room below.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(event.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(
            stringResource(R.string.team_event_info, event.version, expiry),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.team_identity, stringResource(identityLabel(event.identity))),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = zonesLabel },
        ) {
            event.zones.forEach { zone ->
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(zone, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
        BigButton(stringResource(R.string.team_show_codes), onShowCodes)
        // The secondary tools form one tight group under the main button.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = actions.assignBeacon, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.beacon_assign_title)) }
            OutlinedButton(onClick = actions.openNetwork, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.team_open_network)) }
            if (event.publicAlerts) {
                OutlinedButton(onClick = { composing = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.public_alert_open)) }
            }
        }
        if (event.publicAlerts) {
            HorizontalDivider(Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                stringResource(R.string.public_alert_showing),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().semantics { heading() },
            )
            Text(
                stringResource(R.string.public_alert_showing_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            if (ui.publicAlerts.isEmpty()) {
                Text(
                    stringResource(R.string.public_alert_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            // Many messages scroll inside this section; the page itself only scrolls when the screen is too small.
            Column(
                Modifier.fillMaxWidth().heightIn(max = GUEST_MESSAGES_MAX_HEIGHT).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ui.publicAlerts.forEach { alert -> key(alert.id.value) {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(alert.text, style = MaterialTheme.typography.bodyLarge)
                                Text(clockTime(alert.atWall), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { removing = alert.id.value }) { Text(stringResource(R.string.public_alert_remove)) }
                        }
                    }
                } }
            }
        }
    }
    removing?.let { id ->
        val alert = ui.publicAlerts.firstOrNull { it.id.value == id }
        if (alert == null) {
            removing = null
        } else {
            AlertDialog(
                onDismissRequest = { removing = null },
                title = { Text(stringResource(R.string.public_alert_remove_title)) },
                text = { Text(alert.text) },
                confirmButton = {
                    TextButton(onClick = {
                        removing = null
                        actions.withdrawPublicAlert(alert.id)
                    }) { Text(stringResource(R.string.public_alert_remove)) }
                },
                dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
            )
        }
    }
    if (composing) {
        PublicAlertDialog(onSend = {
            composing = false
            actions.sendPublicAlert(it)
        }, onDismiss = { composing = false })
    }
}

/** Two steps on purpose: write, then confirm with the reminder that it is no evacuation. */
@Composable
private fun PublicAlertDialog(onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (!confirming) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.public_alert_open)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    GuestStatusCard(stringResource(R.string.public_alert_calm), StatusTone.WARNING)
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(fairylight.core.PublicAlert.MAX_TEXT_LENGTH) },
                        label = { Text(stringResource(R.string.public_alert_label)) },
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

private val GUEST_MESSAGES_MAX_HEIGHT = 320.dp
