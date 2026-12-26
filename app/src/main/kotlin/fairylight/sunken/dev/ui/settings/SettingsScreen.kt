package fairylight.sunken.dev.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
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
    val becomeBeacon: () -> Unit = {},
    val setBusy: (Boolean) -> Unit = {},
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
        NameCard(ui.profile, ui.status, onEdit = actions.editProfile, onBusy = actions.setBusy)
        if (ui.info == null) {
            SettingsHeading(stringResource(R.string.settings_group_event))
            TileGrid(
                listOf(
                    TileSpec(Icons.Filled.Create, stringResource(R.string.settings_organize), stringResource(R.string.settings_organize_summary), onClick = actions.organize),
                    TileSpec(ImageVector.vectorResource(R.drawable.ic_beacon), stringResource(R.string.settings_become_beacon), stringResource(R.string.settings_become_beacon_summary), onClick = actions.becomeBeacon),
                ),
            )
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

/**
 * Name and pronouns as teammates see them, which a tap edits. A team member's [status] is chosen beside
 * them, or below when a long name or large text leaves no room; what it means stands under the card.
 */
@Composable
private fun NameCard(profile: UserProfile?, status: MemberChoice?, onEdit: () -> Unit, onBusy: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = MaterialTheme.shapes.card, color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            if (status == null) {
                NameRow(profile, busy = null, pencilAtEnd = true, onEdit, Modifier.fillMaxWidth().padding(8.dp))
            } else {
                FlowRow(
                    Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    NameRow(profile, status.busy, pencilAtEnd = false, onEdit, Modifier)
                    StatusChoice(status, onBusy, Modifier.padding(8.dp))
                }
            }
        }
        if (status != null) StatusHint(status)
    }
}

@Composable
private fun NameRow(profile: UserProfile?, busy: Boolean?, pencilAtEnd: Boolean, onEdit: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onEdit).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AccountIcon(profile?.name, size = 48.dp, busy = busy)
        Column(Modifier.weight(1f, fill = pencilAtEnd)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(profile?.name ?: stringResource(R.string.settings_profile), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                if (!pencilAtEnd) Icon(Icons.Filled.Edit, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
            val second = if (profile == null) stringResource(R.string.settings_profile_unset) else profile.pronouns
            if (!second.isNullOrBlank()) Text(second, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (pencilAtEnd) Icon(Icons.Filled.Edit, contentDescription = null, tint = colors.onSurfaceVariant)
    }
}

/** Free or busy as two sides of one pill, the chosen one in the colours that status has in the teammates list; neither can be chosen before the team session runs. */
@Composable
private fun StatusChoice(status: MemberChoice, onBusy: (Boolean) -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.background(colors.surfaceContainerHighest, CircleShape).padding(4.dp).selectableGroup()) {
        for (busy in listOf(false, true)) {
            val chosen = status.busy == busy
            Box(
                Modifier
                    .clip(CircleShape)
                    .selectable(selected = chosen, enabled = status.busy != null, role = Role.RadioButton, onClick = { onBusy(busy) })
                    .background(if (!chosen) Color.Transparent else if (busy) colors.secondaryContainer else colors.tertiaryContainer)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 40.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(if (busy) R.string.team_busy else R.string.team_free),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (!chosen) colors.onSurfaceVariant else if (busy) colors.onSecondaryContainer else colors.onTertiaryContainer,
                )
            }
        }
    }
}

/** When this phone rings with the chosen status; the longer of both texts keeps the place, so switching moves nothing. */
@Composable
private fun StatusHint(status: MemberChoice) {
    Box(Modifier.padding(horizontal = 16.dp)) {
        for (busy in listOf(false, true)) {
            Text(
                stringResource(if (busy) R.string.status_busy_hint else R.string.status_free_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (status.busy == busy) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
            )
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
