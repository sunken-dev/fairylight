package fairylight.sunken.dev.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.team.AlertPrefs
import fairylight.sunken.dev.team.AlertSound
import fairylight.sunken.dev.ui.common.AppTopBar

/** Settings › Alert sound: how a team phone rings for alerts, all on one page. */
@Composable
fun AlertSettingsScreen(
    prefs: AlertPrefs,
    soundName: String,
    onRingWhenSilent: (Boolean) -> Unit,
    onAlertSound: (AlertSound) -> Unit,
    onPickSound: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.settings_alert_settings),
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
            SettingsGroup(stringResource(R.string.settings_alert_sound)) {
                Column(Modifier.selectableGroup()) {
                    listOf(
                        AlertSound.ALARM_VOLUME to R.string.alert_sound_alarm,
                        AlertSound.FULL_VOLUME to R.string.alert_sound_full,
                        AlertSound.VIBRATE_ONLY to R.string.alert_sound_vibrate,
                    ).forEach { (sound, label) ->
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(selected = prefs.sound == sound, role = Role.RadioButton, onClick = { onAlertSound(sound) })
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = prefs.sound == sound, onClick = null)
                            Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
            }
            SettingsGroup(stringResource(R.string.settings_alert_tone)) {
                // The phone's own sound picker lists every alarm sound and plays it on selection.
                val canPick = prefs.sound != AlertSound.VIBRATE_ONLY
                ListItem(
                    headlineContent = { Text(soundName) },
                    supportingContent = { Text(stringResource(R.string.settings_alert_tone_summary)) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable(enabled = canPick, role = Role.Button, onClick = onPickSound),
                )
            }
            SettingsGroup(stringResource(R.string.settings_silent_mode)) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_ring_silent)) },
                    supportingContent = { Text(stringResource(R.string.settings_ring_silent_summary)) },
                    trailingContent = { Switch(checked = prefs.ringWhenSilent, onCheckedChange = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.toggleable(value = prefs.ringWhenSilent, role = Role.Switch, onValueChange = onRingWhenSilent),
                )
            }
        }
    }
}
