package fairylight.sunken.dev.ui.team

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.Close
import fairylight.sunken.dev.ui.guest.PracticeBanner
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
    TEAM(R.string.team_tab_team, Icons.Filled.AccountCircle),
    MORE(R.string.team_tab_more, Icons.Filled.Menu),
}

/** Team phone home (spec: tabs Alerts, Team, More). */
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
    /** Team practice: banner, close button and a guide pinned to the bottom. */
    practice: Boolean = false,
    onClose: (() -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
) {
    var tab by rememberSaveable { mutableIntStateOf(TeamTab.ALERTS.ordinal) }
    val openAlerts = ui.alerts.count { it.open && !it.mine }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column {
                AppTopBar(
                    title = stringResource(if (practice) R.string.settings_practice else R.string.team_title),
                    navigationIcon = {
                        if (onClose != null) {
                            IconButton(onClick = onClose) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.practice_close))
                            }
                        }
                    },
                    actions = {
                        if (!practice) {
                            IconButton(onClick = onOpenSettings) {
                                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                            }
                        }
                    },
                )
                if (practice) PracticeBanner()
            }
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
            // Slides in and out instead of pushing the list down at once.
            val reducedMotion = LocalReducedMotion.current
            AnimatedVisibility(
                ui.olderCodeSeen,
                enter = if (reducedMotion) EnterTransition.None else expandVertically(),
                exit = if (reducedMotion) ExitTransition.None else shrinkVertically(),
            ) {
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
            Box(Modifier.weight(1f)) {
                when (TeamTab.entries.getOrElse(tab) { TeamTab.ALERTS }) {
                    TeamTab.ALERTS -> AlertsTab(team, ui, actions)
                    TeamTab.TEAM -> TeamToolsTab(team, ui, actions)
                    TeamTab.MORE -> MoreTab(team, ui, actions, onShowCodes)
                }
            }
            // Below the tab content, never over it, so the Report button stays reachable in practice.
            // Its height only grows, so a shorter next step never moves the content above it.
            if (bottom != null) {
                var guideHeight by remember { mutableIntStateOf(0) }
                val density = LocalDensity.current
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = with(density) { guideHeight.toDp() })
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .onSizeChanged { guideHeight = maxOf(guideHeight, it.height + with(density) { 16.dp.roundToPx() }) },
                    contentAlignment = Alignment.BottomCenter,
                ) { bottom() }
            }
        }
    }
}
