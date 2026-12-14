package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.guest.GuestStatusCard
import fairylight.sunken.dev.ui.guest.StatusTone

private enum class TeamTab(val label: Int, val icon: ImageVector) {
    ALERTS(R.string.team_tab_alerts, Icons.Filled.Notifications),
    SIGHTINGS(R.string.team_tab_sightings, Icons.Filled.Person),
    TEAM(R.string.team_tab_team, Icons.Filled.AccountCircle),
    MORE(R.string.team_tab_more, Icons.Filled.Menu),
}

/** Team phone home (spec: tabs Alerts, Sightings, Team, More). */
@Composable
fun TeamHomeScreen(
    team: TeamCode,
    deviceSecure: Boolean,
    onShowCodes: () -> Unit,
    onOpenSettings: () -> Unit,
    onSetScreenLock: () -> Unit,
    ui: TeamUi = TeamUi.EMPTY,
    actions: TeamActions = TeamActions(),
    notificationsAllowed: Boolean = true,
    onOpenAppSettings: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableIntStateOf(TeamTab.ALERTS.ordinal) }
    val openAlerts = ui.alerts.count { it.open }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.team_title),
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color.Transparent) {
                TeamTab.entries.forEach { entry ->
                    NavigationBarItem(
                        selected = tab == entry.ordinal,
                        onClick = { tab = entry.ordinal },
                        icon = {
                            if (entry == TeamTab.ALERTS && openAlerts > 0) {
                                BadgedBox(badge = { Badge { Text(openAlerts.toString()) } }) { Icon(entry.icon, contentDescription = null) }
                            } else {
                                Icon(entry.icon, contentDescription = null)
                            }
                        },
                        label = { Text(stringResource(entry.label)) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (ui.olderCodeSeen) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    GuestStatusCard(stringResource(R.string.team_old_code), StatusTone.WARNING)
                }
            }
            if (!deviceSecure) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    GuestStatusCard(stringResource(R.string.team_no_screen_lock), StatusTone.WARNING)
                    Button(onClick = onSetScreenLock, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.scan_set_screen_lock)) }
                }
            }
            if (!notificationsAllowed) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    GuestStatusCard(stringResource(R.string.team_notifications_off), StatusTone.WARNING)
                    Button(onClick = onOpenAppSettings, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.setup_open_app_settings)) }
                }
            }
            when (TeamTab.entries[tab]) {
                TeamTab.ALERTS -> AlertsTab(team, ui, actions)
                TeamTab.SIGHTINGS -> SightingsTab(team, ui, actions)
                TeamTab.TEAM -> TeamToolsTab(team, ui, actions)
                TeamTab.MORE -> MoreTab(team, actions, onShowCodes)
            }
        }
    }
}
