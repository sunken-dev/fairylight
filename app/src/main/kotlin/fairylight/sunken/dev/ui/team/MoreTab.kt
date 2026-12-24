package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.BigButton
import fairylight.sunken.dev.ui.organizer.identityLabel
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun MoreTab(team: TeamCode, ui: TeamUi, actions: TeamActions, onShowCodes: () -> Unit, top: @Composable (gap: Modifier) -> Unit = {}) {
    val event = team.event
    val expiry = dateAndTime(Instant.ofEpochMilli(event.expiresAtMillis).atZone(ZoneId.systemDefault()))
    val zonesLabel = stringResource(R.string.organizer_zones) + ": " + event.zones.joinToString()
    // One scrolling page, top-aligned: the event and its tools.
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            top(Modifier.padding(bottom = 12.dp))
            Text(event.name, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        }
        Text(
            stringResource(R.string.team_event_info, event.version, expiry),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        event.helpPointName?.let { helpPoint ->
            Text(
                stringResource(R.string.team_help_point, helpPoint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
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
        }
    }
}
