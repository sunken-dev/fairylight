package fairylight.sunken.dev.ui.settings

import fairylight.sunken.dev.team.AlertSound
import fairylight.sunken.dev.team.AlertPrefs
import androidx.compose.ui.Alignment
import androidx.compose.material3.Switch
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.common.IconBadge
import fairylight.sunken.dev.BuildConfig
import fairylight.sunken.dev.R

/** What the settings screen needs to know about tonight's event. */
enum class EventSettingsState { NONE, GUEST, TEAM }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    event: EventSettingsState,
    onBack: () -> Unit,
    onGuestTour: () -> Unit,
    onTeamTour: () -> Unit,
    onSetupGuide: () -> Unit,
    onScan: () -> Unit,
    onOrganize: () -> Unit,
    onShowCodes: () -> Unit,
    onLeaveEvent: () -> Unit,
    onAboutTapped: () -> Unit = {},
    onShareCode: () -> Unit = {},
    profile: String? = null,
    onEditProfile: () -> Unit = {},
    onUseAsAnchor: (() -> Unit)? = null,
    alertPrefs: AlertPrefs? = null,
    onRingWhenSilent: (Boolean) -> Unit = {},
    onAlertSound: (AlertSound) -> Unit = {},
) {
    val context = LocalContext.current
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsGroup(stringResource(R.string.settings_group_you)) {
                SettingsRow(Icons.Filled.Person, stringResource(R.string.settings_profile), profile ?: stringResource(R.string.settings_profile_unset), onEditProfile)
            }
            if (event == EventSettingsState.TEAM && alertPrefs != null) {
                SettingsGroup(stringResource(R.string.settings_group_alerts)) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_ring_silent)) },
                        supportingContent = { Text(stringResource(R.string.settings_ring_silent_summary)) },
                        trailingContent = { Switch(checked = alertPrefs.ringWhenSilent, onCheckedChange = null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.toggleable(
                            value = alertPrefs.ringWhenSilent,
                            role = Role.Switch,
                            onValueChange = onRingWhenSilent,
                        ),
                    )
                    Text(
                        stringResource(R.string.settings_alert_sound),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                    )
                    Column(Modifier.selectableGroup()) {
                        listOf(
                            AlertSound.ALARM_VOLUME to R.string.alert_sound_alarm,
                            AlertSound.FULL_VOLUME to R.string.alert_sound_full,
                            AlertSound.VIBRATE_ONLY to R.string.alert_sound_vibrate,
                        ).forEach { (sound, label) ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .selectable(selected = alertPrefs.sound == sound, role = Role.RadioButton, onClick = { onAlertSound(sound) })
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = alertPrefs.sound == sound, onClick = null)
                                Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                }
            }
            SettingsGroup(stringResource(R.string.settings_group_event)) {
                SettingsRow(Icons.Filled.Search, stringResource(R.string.settings_scan), stringResource(R.string.settings_scan_summary), onScan)
                if (event == EventSettingsState.NONE) {
                    SettingsRow(Icons.Filled.Create, stringResource(R.string.settings_organize), stringResource(R.string.settings_organize_summary), onOrganize)
                }
                if (event != EventSettingsState.NONE) {
                    SettingsRow(Icons.Filled.Share, stringResource(R.string.settings_share_code), stringResource(R.string.settings_share_code_summary), onShareCode)
                }
                if (event == EventSettingsState.TEAM) {
                    SettingsRow(Icons.AutoMirrored.Filled.List, stringResource(R.string.team_show_codes), stringResource(R.string.settings_codes_summary), onShowCodes)
                }
                if (onUseAsAnchor != null) {
                    SettingsRow(Icons.Filled.LocationOn, stringResource(R.string.settings_anchor), stringResource(R.string.settings_anchor_summary), onUseAsAnchor)
                }
                if (event != EventSettingsState.NONE) {
                    SettingsRow(
                        Icons.AutoMirrored.Filled.ExitToApp,
                        stringResource(R.string.settings_leave),
                        stringResource(R.string.settings_leave_summary),
                        onClick = { confirmLeave = true },
                    )
                }
            }
            SettingsGroup(stringResource(R.string.settings_group_help)) {
                SettingsRow(Icons.Filled.PlayArrow, stringResource(R.string.settings_tour_guest), stringResource(R.string.settings_tour_guest_summary), onGuestTour)
                SettingsRow(Icons.Filled.PlayArrow, stringResource(R.string.settings_tour_team), stringResource(R.string.settings_tour_team_summary), onTeamTour)
                SettingsRow(Icons.Filled.Build, stringResource(R.string.settings_setup), stringResource(R.string.settings_setup_summary), onSetupGuide)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    SettingsRow(
                        Icons.Filled.Face,
                        stringResource(R.string.settings_language),
                        stringResource(R.string.settings_language_summary),
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                            )
                        },
                    )
                }
            }
            SettingsGroup(stringResource(R.string.settings_group_app)) {
                ListItem(
                    leadingContent = { IconBadge(Icons.Filled.Info, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant) },
                    supportingContent = { Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClick = onAboutTapped),
                ) {
                    Text(stringResource(R.string.settings_about))
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.settings_leave_title)) },
            text = { Text(stringResource(if (event == EventSettingsState.TEAM) R.string.settings_leave_text_team else R.string.settings_leave_text_guest)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onLeaveEvent()
                }) { Text(stringResource(R.string.settings_leave_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) { content() }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { IconBadge(icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) },
        supportingContent = { Text(summary) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    ) { Text(title) }
}
