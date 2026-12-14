package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fairylight.core.ZoneId
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.R
import fairylight.sunken.dev.team.TeamProfile

/** Asks a team member once per event for a short name and their zone. Without [onDismiss] it cannot be skipped. */
@Composable
fun TeamProfileDialog(zones: List<String>, initial: TeamProfile?, onSave: (TeamProfile) -> Unit, onDismiss: (() -> Unit)?) {
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    var zone by rememberSaveable { mutableStateOf(initial?.zone?.value) }
    val valid = TeamProfile.validName(name) && zone != null
    AlertDialog(
        onDismissRequest = { onDismiss?.invoke() },
        title = { Text(stringResource(R.string.team_profile_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.team_profile_text), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.filterNot(Char::isISOControl).let { v -> v.take(if (v.length > TeamMessage.MAX_NAME_LENGTH && Character.isHighSurrogate(v[TeamMessage.MAX_NAME_LENGTH - 1])) TeamMessage.MAX_NAME_LENGTH - 1 else TeamMessage.MAX_NAME_LENGTH) } },
                    label = { Text(stringResource(R.string.team_profile_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.team_profile_zone), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    zones.forEachIndexed { index, label ->
                        FilterChip(selected = zone == index, onClick = { zone = index }, label = { Text(label) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { zone?.let { onSave(TeamProfile(name.trim(), ZoneId(it))) } }, enabled = valid) {
                Text(stringResource(R.string.team_profile_save))
            }
        },
        dismissButton = onDismiss?.let { dismiss -> { TextButton(onClick = dismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } } },
    )
}
