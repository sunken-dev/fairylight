package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.draw.alpha
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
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
    customSoundName: String?,
    onRingWhenSilent: (Boolean) -> Unit,
    onAlwaysVibrate: (Boolean) -> Unit,
    onAlertSound: (AlertSound) -> Unit,
    onUseAppSound: () -> Unit,
    onUsePhoneSound: () -> Unit,
    onPickSound: () -> Unit,
    previewPlaying: Boolean,
    previewProgress: () -> Float,
    onPreviewAppSound: () -> Unit,
    /** The preview has played to its end, also when the player never reports so itself. */
    onPreviewEnded: () -> Unit,
    onBack: () -> Unit,
    /** Set when tonight's organizer decided how alerts ring; says so above the options. */
    ruleNote: String? = null,
    /** The organizer decided that every phone vibrates, so the switch is on and fixed. */
    vibratesByEvent: Boolean = false,
    /** Do Not Disturb lets no alarm through now, whatever is chosen here. */
    alarmsBlocked: Boolean = false,
    onAllowAlarms: () -> Unit = {},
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
            if (alarmsBlocked) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)) {
                        Text(stringResource(R.string.alarms_blocked), style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = onAllowAlarms,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                            modifier = Modifier.align(Alignment.End),
                        ) { Text(stringResource(R.string.alarms_blocked_change)) }
                    }
                }
            }
            if (ruleNote != null) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(ruleNote, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
            }
            SettingsGroup(stringResource(R.string.settings_alert_sound)) {
                Column(Modifier.selectableGroup()) {
                    listOf(
                        AlertSound.FULL_VOLUME to R.string.alert_sound_full,
                        AlertSound.ALARM_VOLUME to R.string.alert_sound_alarm,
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
                val canPick = prefs.sound != AlertSound.VIBRATE_ONLY
                val custom = prefs.soundUri != null && prefs.soundUri != AlertPrefs.PHONE_ALARM
                Column(Modifier.selectableGroup()) {
                    SoundRow(stringResource(R.string.alert_tone_app), selected = prefs.soundUri == null, enabled = canPick, onClick = onUseAppSound) {
                        PlayStopButton(playing = previewPlaying && canPick, progress = previewProgress, enabled = canPick, onClick = onPreviewAppSound, onEnded = onPreviewEnded)
                    }
                    SoundRow(stringResource(R.string.alert_tone_phone), selected = prefs.soundUri == AlertPrefs.PHONE_ALARM, enabled = canPick, onClick = onUsePhoneSound)
                    // The phone's own picker lists every alarm sound and plays it on selection.
                    SoundRow(
                        if (custom && customSoundName != null) stringResource(R.string.alert_tone_other_named, customSoundName) else stringResource(R.string.alert_tone_other),
                        selected = custom,
                        enabled = canPick,
                        onClick = onPickSound,
                    )
                }
            }
            SettingsGroup(stringResource(R.string.settings_silent_mode)) {
                val vibrates = prefs.vibratesAlways || vibratesByEvent
                val canChoose = !vibratesByEvent && prefs.sound != AlertSound.VIBRATE_ONLY
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_always_vibrate)) },
                    supportingContent = { Text(stringResource(R.string.settings_always_vibrate_summary)) },
                    trailingContent = { Switch(checked = vibrates, enabled = canChoose, onCheckedChange = null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.toggleable(value = vibrates, enabled = canChoose, role = Role.Switch, onValueChange = onAlwaysVibrate)
                        .alpha(if (canChoose) 1f else 0.38f),
                )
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

@Composable
private fun SoundRow(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 12.dp)
            .alpha(if (enabled) 1f else 0.38f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 12.dp))
        trailing()
    }
}

/**
 * A round play button that becomes a stop button while the sound plays; a ring around it fills as
 * the sound plays, and [onEnded] is called once it is full.
 */
@Composable
private fun PlayStopButton(playing: Boolean, progress: () -> Float, enabled: Boolean, onClick: () -> Unit, onEnded: () -> Unit) {
    val shown = remember { mutableFloatStateOf(0f) }
    val ended by rememberUpdatedState(onEnded)
    LaunchedEffect(playing) {
        shown.floatValue = 0f
        while (playing) {
            val played = progress()
            if (played >= 1f) {
                ended()
                break
            }
            shown.floatValue = played
            withFrameNanos { }
        }
    }
    val label = stringResource(if (playing) R.string.alert_tone_app_stop else R.string.alert_tone_app_play)
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier.size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(48.dp)) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2
            val arc = Size(size.width - stroke, size.height - stroke)
            drawCircle(track, style = Stroke(stroke), radius = arc.width / 2)
            drawArc(primary, startAngle = -90f, sweepAngle = 360f * shown.floatValue, useCenter = false, topLeft = Offset(inset, inset), size = arc, style = Stroke(stroke, cap = StrokeCap.Butt))
        }
        Box(Modifier.size(36.dp).clip(CircleShape).background(primary), contentAlignment = Alignment.Center) {
            if (playing) {
                Box(Modifier.size(14.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.onPrimary))
            } else {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(22.dp))
            }
        }
    }
}
