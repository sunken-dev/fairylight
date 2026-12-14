package fairylight.sunken.dev.ui.team

import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
import fairylight.sunken.dev.ui.common.BigButton
import fairylight.sunken.dev.ui.common.CenteredColumn
import fairylight.sunken.dev.ui.common.GlowingLogo
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.guest.GuestStatusCard
import fairylight.sunken.dev.ui.guest.StatusTone
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Team mode home. Alerts, sightings and the other team features come with the team plan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamHomeScreen(
    team: TeamCode,
    deviceSecure: Boolean,
    onShowCodes: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetScreenLock: () -> Unit,
) {
    val event = team.event
    val expiry = Instant.ofEpochMilli(event.expiresAtMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                title = { Text(stringResource(R.string.team_title)) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
    ) { padding ->
        CenteredColumn(Modifier.padding(padding), spacing = 16.dp) {
            if (!deviceSecure) {
                GuestStatusCard(stringResource(R.string.team_no_screen_lock), StatusTone.WARNING)
                Button(onClick = onSetScreenLock, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_set_screen_lock)) }
            }
            GlowingLogo(width = 160.dp)
            Text(event.name, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            Text(
                stringResource(R.string.team_event_info, event.version, expiry),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.team_identity, stringResource(fairylight.sunken.dev.ui.organizer.identityLabel(event.identity))),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            GuestStatusCard(stringResource(R.string.team_coming_soon), StatusTone.INFO)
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
        }
    }
}
