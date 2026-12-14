package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.event.GuestIdentity
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.CenteredColumn

@Composable
internal fun AlertsTab(team: TeamCode, ui: TeamUi, actions: TeamActions) {
    if (ui.alerts.isEmpty()) {
        CenteredColumn {
            Text(stringResource(R.string.alerts_empty), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(ui.alerts, key = { it.id.value }) { alert -> AlertCard(team, ui, alert, actions) }
    }
}

@Composable
private fun AlertCard(team: TeamCode, ui: TeamUi, alert: TeamAlert, actions: TeamActions) {
    val open = alert.open
    val urgent = alert.phase == TeamAlertPhase.NEW || alert.phase == TeamAlertPhase.RECEIVED
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (urgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // The texts are read as one item; the buttons stay separate actions.
            Column(Modifier.semantics(mergeDescendants = true) { heading() }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(zoneName(team.event, alert.zone), style = MaterialTheme.typography.titleLarge)
            Text("${ago(ui.monoNow, alert.heardAtMillis)} · ${clockTime(ui.wallTimeOf(alert.heardAtMillis))}", style = MaterialTheme.typography.bodyMedium)
            alert.guest?.let {
                val text = if (team.event.identity == GuestIdentity.WRIST_NUMBER) R.string.alert_guest_number else R.string.alert_guest_name
                Text(stringResource(text, it), style = MaterialTheme.typography.bodyLarge)
            }
            if (!alert.hasEventCode) Text(stringResource(R.string.alert_no_code), style = MaterialTheme.typography.bodyMedium)
            Text(phaseText(alert), style = MaterialTheme.typography.titleMedium)
            }
            if (open) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    if (urgent) Button(onClick = { actions.imComing(alert.id) }) { Text(stringResource(R.string.alert_coming)) }
                    OutlinedButton(onClick = { actions.find(alert) }) { Text(stringResource(R.string.alert_find)) }
                    OutlinedButton(onClick = { actions.resolve(alert.id) }) { Text(stringResource(R.string.alert_resolve)) }
                }
            }
        }
    }
}

@Composable
private fun phaseText(alert: TeamAlert): String = when (alert.phase) {
    TeamAlertPhase.NEW -> stringResource(R.string.alert_state_new)
    TeamAlertPhase.RECEIVED -> stringResource(R.string.alert_state_received)
    TeamAlertPhase.COMING -> stringResource(if (alert.comingIsMe) R.string.alert_state_coming_me else R.string.alert_state_coming)
    TeamAlertPhase.RESOLVED -> stringResource(R.string.alert_state_resolved, alert.resolvedBy ?: "")
}
