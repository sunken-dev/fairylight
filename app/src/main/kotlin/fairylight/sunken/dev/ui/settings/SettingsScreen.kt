package fairylight.sunken.dev.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import fairylight.sunken.dev.ui.theme.card
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.event.EventInfo
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.R
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.ui.common.AccountIcon
import fairylight.sunken.dev.ui.common.TileGrid
import fairylight.sunken.dev.ui.common.TileSpec
import fairylight.sunken.dev.ui.guest.SavedWristNumberInput
import fairylight.sunken.dev.ui.team.dateAndTime
import java.time.Instant
import java.time.ZoneId

/** The phone's part in tonight's event. */
enum class EventSettingsState { NONE, GUEST, TEAM }

/** What can be done on the Profile page, and where it leads. */
data class SettingsActions(
    val editProfile: () -> Unit = {},
    val switchToTeam: () -> Unit = {},
    val setWristNumber: (String) -> Unit = {},
    val showCodes: () -> Unit = {},
    val scan: () -> Unit = {},
    val switchToGuest: () -> Unit = {},
    val openNetwork: () -> Unit = {},
    val leaveEvent: () -> Unit = {},
    val organize: () -> Unit = {},
    val openThisPhone: () -> Unit = {},
    val openHelpAndApp: () -> Unit = {},
)

/** The Profile page: who uses this phone, what they do at tonight's event, and the way to the settings of the phone and the app. */
@Composable
fun SettingsScreen(ui: SettingsUi, onBack: () -> Unit, actions: SettingsActions) {
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    var editingWrist by rememberSaveable { mutableStateOf(false) }
    var confirmGuestMode by rememberSaveable { mutableStateOf(false) }
    SettingsPage(stringResource(R.string.settings_title), onBack) {
        NameCard(ui.profile, actions.editProfile)
        if (ui.info == null) {
            SettingsHeading(stringResource(R.string.settings_group_event))
            TileGrid(listOf(TileSpec(Icons.Filled.Create, stringResource(R.string.settings_organize), stringResource(R.string.settings_organize_summary), onClick = actions.organize)))
        } else {
            Column {
                SettingsHeading(stringResource(R.string.settings_current_event, ui.info.name))
                Text(
                    eventLine(ui.info),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp),
                )
            }
            TileGrid(eventTiles(ui, actions, onGiveWristNumber = { editingWrist = true }, onSwitchToGuest = { confirmGuestMode = true }))
            TextButton(
                onClick = { confirmLeave = true },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.settings_leave))
            }
        }
        SettingsHeading(stringResource(R.string.settings_group_settings))
        TileGrid(
            listOf(
                TileSpec(
                    Icons.Filled.Build,
                    stringResource(R.string.settings_this_phone),
                    thisPhoneSummary(ui.event == EventSettingsState.TEAM, offersWifi = ui.wifiRangeExtender != null),
                    opensPage = true,
                    onClick = actions.openThisPhone,
                ),
                TileSpec(
                    Icons.Filled.Info,
                    stringResource(R.string.settings_help_app),
                    stringResource(if (ui.event == EventSettingsState.NONE) R.string.settings_help_app_summary_no_event else R.string.settings_help_app_summary),
                    opensPage = true,
                    onClick = actions.openHelpAndApp,
                ),
            ),
        )
    }

    if (confirmGuestMode && ui.canSwitchToGuest) {
        AlertDialog(
            onDismissRequest = { confirmGuestMode = false },
            title = { Text(stringResource(R.string.settings_guest_mode_title)) },
            text = { Text(stringResource(R.string.settings_guest_mode_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmGuestMode = false
                    actions.switchToGuest()
                }) { Text(stringResource(R.string.settings_guest_mode_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmGuestMode = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }

    if (editingWrist && ui.wristIdentity != null) {
        var number by rememberSaveable { mutableStateOf(ui.wristNumber) }
        AlertDialog(
            onDismissRequest = { editingWrist = false },
            title = { Text(stringResource(ui.wristIdentity.label)) },
            text = { SavedWristNumberInput(ui.wristIdentity, number, onValueChange = { number = it }) },
            confirmButton = {
                TextButton(onClick = {
                    editingWrist = false
                    actions.setWristNumber(ui.wristIdentity.limit(number))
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
                val teamCodeOnPhone = ui.event == EventSettingsState.TEAM || ui.canSwitchToTeam
                Text(stringResource(if (teamCodeOnPhone) R.string.settings_leave_text_team else R.string.settings_leave_text_guest))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    actions.leaveEvent()
                }) { Text(stringResource(R.string.settings_leave_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
}

/** Name and pronouns as teammates see them, on a card that edits them. */
@Composable
private fun NameCard(profile: UserProfile?, onEdit: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onEdit,
        shape = MaterialTheme.shapes.card,
        color = colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            AccountIcon(profile?.name, size = 48.dp)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(profile?.name ?: stringResource(R.string.settings_profile), style = MaterialTheme.typography.titleMedium)
                val second = if (profile == null) stringResource(R.string.settings_profile_unset) else profile.pronouns
                if (!second.isNullOrBlank()) Text(second, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Icon(Icons.Filled.Edit, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

/** Until when the event runs and, when it has one, where its help point is. */
@Composable
private fun eventLine(event: EventInfo): String {
    val until = dateAndTime(Instant.ofEpochMilli(event.expiresAtMillis).atZone(ZoneId.systemDefault()))
    return listOfNotNull(
        stringResource(R.string.settings_event_until, until),
        event.helpPointName?.let { stringResource(R.string.team_help_point, it) },
    ).joinToString(" · ")
}

/** What this phone can do at tonight's event, the most used first. */
@Composable
private fun eventTiles(ui: SettingsUi, actions: SettingsActions, onGiveWristNumber: () -> Unit, onSwitchToGuest: () -> Unit): List<TileSpec> {
    val team = ui.event == EventSettingsState.TEAM
    return buildList {
        if (ui.canSwitchToTeam) {
            add(TileSpec(ImageVector.vectorResource(R.drawable.ic_group), stringResource(R.string.settings_team_mode), stringResource(R.string.settings_team_mode_summary), onClick = actions.switchToTeam))
        }
        if (ui.wristIdentity != null) {
            // Given here ahead, it goes out with every call (plan-13 design, item 9).
            add(TileSpec(Icons.Filled.Edit, stringResource(ui.wristIdentity.label), ui.wristNumber.ifEmpty { stringResource(R.string.settings_wrist_unset) }, onClick = onGiveWristNumber))
        }
        add(
            TileSpec(
                ImageVector.vectorResource(R.drawable.ic_qr_scan),
                stringResource(R.string.settings_code),
                stringResource(if (team) R.string.settings_code_share else R.string.settings_scan),
                onClick = if (team) actions.showCodes else actions.scan,
            ),
        )
        if (ui.canSwitchToGuest) {
            add(TileSpec(Icons.Filled.Face, stringResource(R.string.settings_guest_mode), stringResource(R.string.settings_guest_mode_summary), onClick = onSwitchToGuest))
        }
        if (team) {
            add(TileSpec(Icons.Filled.LocationOn, stringResource(R.string.network_title), summary = null, onClick = actions.openNetwork))
        }
    }
}

/** What the event calls the way guests identify themselves. */
private val GuestIdentity.label: Int get() = if (allowsName) R.string.identity_name_or_number else R.string.settings_wrist

/** What the page "This phone" holds on this phone, in the order of its rows. */
@Composable
private fun thisPhoneSummary(team: Boolean, offersWifi: Boolean): String = listOfNotNull(
    R.string.settings_part_sound.takeIf { team },
    R.string.settings_part_battery.takeIf { team },
    R.string.settings_part_wifi.takeIf { offersWifi },
    R.string.settings_part_setup,
    R.string.settings_part_language.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU },
).map { stringResource(it) }.joinToString(", ").replaceFirstChar { it.titlecase() }
