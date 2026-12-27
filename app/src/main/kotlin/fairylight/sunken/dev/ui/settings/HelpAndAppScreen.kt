package fairylight.sunken.dev.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import fairylight.sunken.dev.BuildConfig
import fairylight.sunken.dev.R

/** Profile › Help and app: the tours and the app itself. A team phone chooses which tour, others take the guest tour. */
@Composable
fun HelpAndAppScreen(
    event: EventSettingsState,
    onBack: () -> Unit,
    onGuestTour: () -> Unit,
    onTeamTour: () -> Unit,
    onShareApp: () -> Unit,
    onEventHistory: () -> Unit,
    onAboutTapped: () -> Unit,
    onAttribution: () -> Unit,
) {
    val team = event == EventSettingsState.TEAM
    var choosingTour by rememberSaveable { mutableStateOf(false) }
    SettingsPage(stringResource(R.string.settings_help_app), onBack) {
        SettingsCard {
            SettingsRow(
                Icons.Filled.PlayArrow,
                stringResource(R.string.settings_tour),
                stringResource(if (team) R.string.settings_tour_summary else R.string.settings_tour_guest_summary),
                onClick = { if (team) choosingTour = true else onGuestTour() },
            )
            SettingsRow(Icons.AutoMirrored.Filled.Send, stringResource(R.string.settings_share_app), stringResource(R.string.settings_share_app_summary), onShareApp)
            if (event != EventSettingsState.NONE) {
                SettingsRow(Icons.Filled.DateRange, stringResource(R.string.history_title), stringResource(R.string.history_summary), onEventHistory)
            }
            ListItem(
                leadingContent = { SettingsBadge(Icons.Filled.Info) },
                supportingContent = { Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.GIT_SHA)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onAboutTapped),
            ) {
                Text(stringResource(R.string.settings_about))
            }
            SettingsRow(Icons.Filled.Favorite, stringResource(R.string.attribution_title), stringResource(R.string.attribution_summary), onAttribution)
        }
    }
    if (choosingTour && team) {
        AlertDialog(
            onDismissRequest = { choosingTour = false },
            title = { Text(stringResource(R.string.settings_tour)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SettingsRow(Icons.Filled.Face, stringResource(R.string.settings_tour_guest), stringResource(R.string.settings_tour_guest_summary)) {
                        choosingTour = false
                        onGuestTour()
                    }
                    SettingsRow(ImageVector.vectorResource(R.drawable.ic_group), stringResource(R.string.settings_tour_team), stringResource(R.string.settings_tour_team_summary)) {
                        choosingTour = false
                        onTeamTour()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingTour = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
}
