package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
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
import fairylight.sunken.dev.ui.common.CenteredColumn
import fairylight.sunken.dev.ui.guest.GuestStatusCard
import fairylight.sunken.dev.ui.guest.StatusTone
import fairylight.sunken.dev.ui.organizer.identityLabel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun MoreTab(team: TeamCode, actions: TeamActions, onShowCodes: () -> Unit) {
    val event = team.event
    val expiry = Instant.ofEpochMilli(event.expiresAtMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
    CenteredColumn(spacing = 16.dp) {
        Text(event.name, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(
            stringResource(R.string.team_event_info, event.version, expiry),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.team_identity, stringResource(identityLabel(event.identity))),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(stringResource(R.string.organizer_zones), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            event.zones.forEach { zone ->
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(zone, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
        BigButton(stringResource(R.string.team_show_codes), onShowCodes)
        OutlinedButton(onClick = actions.shareCode, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.settings_share_code)) }
        OutlinedButton(onClick = actions.editProfile, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.team_edit_profile)) }
        GuestStatusCard(stringResource(R.string.team_coming_soon), StatusTone.INFO)
    }
}
