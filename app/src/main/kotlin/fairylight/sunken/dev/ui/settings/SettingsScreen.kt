package fairylight.sunken.dev.ui.settings

import fairylight.sunken.dev.ui.common.screenTitle
import fairylight.sunken.dev.ui.common.SectionHeader
import fairylight.sunken.dev.ui.theme.card
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.ui.res.vectorResource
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.common.IconBadge
import fairylight.sunken.dev.BuildConfig
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.ui.guest.SavedWristNumberInput
import androidx.compose.material.icons.filled.Edit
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
    onAlertSettings: () -> Unit = {},
    onEventHistory: () -> Unit = {},
    onShareApp: () -> Unit = {},
    onSwitchToGuest: (() -> Unit)? = null,
    onSwitchToTeam: (() -> Unit)? = null,
    /** Whether this team phone shares its battery level; null hides the switch (no team phone). */
    shareBattery: SwitchSetting? = null,
    onShareBattery: (Boolean) -> Unit = {},
    /** Whether the mesh also runs over Wi-Fi; null hides the switch (no Wi-Fi Aware on this phone). */
    wifiRangeExtender: SwitchSetting? = null,
    onWifiRangeExtender: (Boolean) -> Unit = {},
    /** How tonight's event lets guests identify themselves; non-null shows "Tonight's event" with the number given ahead. */
    wristIdentity: GuestIdentity? = null,
    wristNumber: String = "",
    onWristNumber: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var editingWrist by rememberSaveable { mutableStateOf(false) }
    var confirmGuestMode by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                modifier = Modifier.screenTitle(stringResource(R.string.settings_title)),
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
            if (wristIdentity != null) {
                // Only while the event runs; given here, it goes out with every call (plan-13 design, item 9).
                SettingsGroup(stringResource(R.string.settings_group_tonight)) {
                    SettingsRow(
                        Icons.Filled.Edit,
                        stringResource(if (wristIdentity.allowsName) R.string.identity_name_or_number else R.string.settings_wrist),
                        if (wristNumber.isEmpty()) stringResource(R.string.settings_wrist_unset) else stringResource(R.string.settings_wrist_set, wristNumber),
                        onClick = { editingWrist = true },
                    )
                }
            }
            SettingsGroup(stringResource(R.string.settings_group_alerts)) {
                SettingsRow(Icons.Filled.Notifications, stringResource(R.string.settings_alert_settings), stringResource(R.string.settings_alert_settings_summary), onAlertSettings)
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
                if (onSwitchToGuest != null) {
                    SettingsRow(Icons.Filled.Face, stringResource(R.string.settings_guest_mode), stringResource(R.string.settings_guest_mode_summary), onClick = { confirmGuestMode = true })
                }
                if (onSwitchToTeam != null) {
                    SettingsRow(Icons.Filled.AccountCircle, stringResource(R.string.settings_team_mode), stringResource(R.string.settings_team_mode_summary), onSwitchToTeam)
                }
                if (shareBattery != null) {
                    SettingsSwitchRow(
                        ImageVector.vectorResource(R.drawable.ic_battery),
                        stringResource(R.string.settings_share_battery),
                        stringResource(R.string.settings_share_battery_summary),
                        shareBattery,
                        onShareBattery,
                    )
                }
                if (wifiRangeExtender != null) {
                    SettingsSwitchRow(
                        ImageVector.vectorResource(R.drawable.ic_wifi),
                        stringResource(R.string.settings_wifi_range_extender),
                        stringResource(R.string.settings_wifi_range_extender_summary),
                        wifiRangeExtender,
                        onWifiRangeExtender,
                    )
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
                if (event == EventSettingsState.TEAM) {
                    SettingsRow(Icons.Filled.PlayArrow, stringResource(R.string.settings_tour_team), stringResource(R.string.settings_tour_team_summary), onTeamTour)
                }
                SettingsRow(Icons.Filled.Build, stringResource(R.string.settings_setup), stringResource(R.string.settings_setup_summary), onSetupGuide)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    SettingsRow(
                        ImageVector.vectorResource(R.drawable.ic_language),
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
                SettingsRow(Icons.Filled.DateRange, stringResource(R.string.history_title), stringResource(R.string.history_summary), onEventHistory)
                SettingsRow(Icons.AutoMirrored.Filled.Send, stringResource(R.string.settings_share_app), stringResource(R.string.settings_share_app_summary), onShareApp)
                ListItem(
                    leadingContent = { IconBadge(Icons.Filled.Info, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant) },
                    supportingContent = { Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.GIT_SHA)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(onClick = onAboutTapped),
                ) {
                    Text(stringResource(R.string.settings_about))
                }
            }
        }
    }

    if (confirmGuestMode && onSwitchToGuest != null) {
        AlertDialog(
            onDismissRequest = { confirmGuestMode = false },
            title = { Text(stringResource(R.string.settings_guest_mode_title)) },
            text = { Text(stringResource(R.string.settings_guest_mode_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmGuestMode = false
                    onSwitchToGuest()
                }) { Text(stringResource(R.string.settings_guest_mode_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmGuestMode = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }

    if (editingWrist && wristIdentity != null) {
        var number by rememberSaveable { mutableStateOf(wristNumber) }
        AlertDialog(
            onDismissRequest = { editingWrist = false },
            title = { Text(stringResource(if (wristIdentity.allowsName) R.string.identity_name_or_number else R.string.settings_wrist)) },
            text = { SavedWristNumberInput(wristIdentity, number, onValueChange = { number = it }) },
            confirmButton = {
                TextButton(onClick = {
                    editingWrist = false
                    onWristNumber(wristIdentity.limit(number))
                }) { Text(stringResource(R.string.settings_wrist_save)) }
            },
            dismissButton = { TextButton(onClick = { editingWrist = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.settings_leave_title)) },
            text = {
                val teamCodeOnPhone = event == EventSettingsState.TEAM || onSwitchToTeam != null
                Text(stringResource(if (teamCodeOnPhone) R.string.settings_leave_text_team else R.string.settings_leave_text_guest))
            },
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
internal fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    SectionHeader(title, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
    Card(
        shape = MaterialTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) { content() }
    }
}

/**
 * A row with a switch, laid out like [SettingsRow]. While the stored choice is read the switch
 * keeps its place unseen and the row cannot be toggled, so nothing moves or flips once it is known.
 */
@Composable
private fun SettingsSwitchRow(icon: ImageVector, title: String, summary: String, setting: SwitchSetting, onChange: (Boolean) -> Unit) {
    val on = setting.on
    ListItem(
        leadingContent = { IconBadge(icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) },
        supportingContent = { Text(summary) },
        trailingContent = {
            if (on == null) {
                Switch(checked = false, onCheckedChange = null, modifier = Modifier.alpha(0f))
            } else {
                Switch(checked = on, onCheckedChange = null)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (on == null) {
            Modifier.semantics(mergeDescendants = true) {}
        } else {
            Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange)
        },
    ) { Text(title) }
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
