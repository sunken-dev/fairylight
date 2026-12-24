package fairylight.sunken.dev.ui.settings

import fairylight.sunken.dev.ui.common.screenTitle
import fairylight.sunken.dev.ui.common.SectionHeader
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.ui.res.vectorResource
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.common.TileGrid
import fairylight.sunken.dev.ui.common.TileSpec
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
    onScan: () -> Unit,
    onOrganize: () -> Unit,
    onShowCodes: () -> Unit,
    onLeaveEvent: () -> Unit,
    onShareCode: () -> Unit = {},
    profile: String? = null,
    onEditProfile: () -> Unit = {},
    onUseAsAnchor: (() -> Unit)? = null,
    onSwitchToGuest: (() -> Unit)? = null,
    onSwitchToTeam: (() -> Unit)? = null,
    /** Whether this phone can run the mesh over Wi-Fi too, which "This phone" then names. */
    offersWifi: Boolean = false,
    onThisPhone: () -> Unit = {},
    onHelpAndApp: () -> Unit = {},
    /** How tonight's event lets guests identify themselves; non-null shows "Tonight's event" with the number given ahead. */
    wristIdentity: GuestIdentity? = null,
    wristNumber: String = "",
    onWristNumber: (String) -> Unit = {},
) {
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
            SectionHeader(stringResource(R.string.settings_group_settings), Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
            TileGrid(
                listOf(
                    TileSpec(
                        ImageVector.vectorResource(R.drawable.ic_smartphone),
                        stringResource(R.string.settings_this_phone),
                        thisPhoneSummary(event == EventSettingsState.TEAM, offersWifi),
                        opensPage = true,
                        onClick = onThisPhone,
                    ),
                    TileSpec(
                        ImageVector.vectorResource(R.drawable.ic_help),
                        stringResource(R.string.settings_help_app),
                        stringResource(if (event == EventSettingsState.NONE) R.string.settings_help_app_summary_no_event else R.string.settings_help_app_summary),
                        opensPage = true,
                        onClick = onHelpAndApp,
                    ),
                ),
            )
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

/** What the page "This phone" holds on this phone, in the order of its rows. */
@Composable
private fun thisPhoneSummary(team: Boolean, offersWifi: Boolean): String = listOfNotNull(
    R.string.settings_part_sound.takeIf { team },
    R.string.settings_part_battery.takeIf { team },
    R.string.settings_part_wifi.takeIf { offersWifi },
    R.string.settings_part_setup,
    R.string.settings_part_language.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU },
).map { stringResource(it) }.joinToString(", ").replaceFirstChar { it.titlecase() }
