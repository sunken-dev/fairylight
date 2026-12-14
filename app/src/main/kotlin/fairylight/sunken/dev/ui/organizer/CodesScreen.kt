package fairylight.sunken.dev.ui.organizer

import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fairylight.core.event.CodeFormat
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.R
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.ui.codes.QrCodeImage
import fairylight.sunken.dev.ui.codes.shareEntranceQr
import fairylight.sunken.dev.ui.codes.shareTeamQr
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import fairylight.sunken.dev.ui.guest.GuestStatusCard
import fairylight.sunken.dev.ui.guest.StatusTone
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodesScreen(team: TeamCode, onNewVersion: () -> Unit, onBack: () -> Unit, onGoToEvent: () -> Unit = onBack) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val shareTitle = stringResource(R.string.codes_entrance)
    val teamShareTitle = stringResource(R.string.codes_team)
    KeepScreenBright()
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                title = { Text(stringResource(R.string.codes_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
            )
        },
        bottomBar = {
            // The obvious way on to the event; the back gesture still works too.
            Button(
                onClick = onGoToEvent,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 56.dp),
            ) { Text(stringResource(R.string.codes_go_to_event), style = MaterialTheme.typography.titleMedium) }
        },
    ) { padding ->
        CodesContent(
            team = team,
            onShareEntrance = { shareEntranceQr(context, it, shareTitle, resources.getString(R.string.share_code_message, team.event.name, it)) },
            onNewVersion = onNewVersion,
            modifier = Modifier.padding(padding),
            onShareTeam = { shareTeamQr(context, it, teamShareTitle, resources.getString(R.string.team_share_message, team.event.name)) },
        )
    }
}

/** Entrance code (public, shareable) and team code (secret, screen only) for one event. */
@Composable
fun CodesContent(
    team: TeamCode,
    onShareEntrance: (String) -> Unit,
    onNewVersion: () -> Unit,
    modifier: Modifier = Modifier,
    onShareTeam: (String) -> Unit = {},
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var sharingTeam by rememberSaveable { mutableStateOf(false) }
    val entranceText = remember(team) { CodeFormat.encodeEntrance(EventKeys.entranceFor(team)) }
    val teamText = remember(team) { CodeFormat.encodeTeam(team) }
    val expiry = Instant.ofEpochMilli(team.event.expiresAtMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
    val labels = listOf(stringResource(R.string.codes_entrance), stringResource(R.string.codes_team))

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = tab == index,
                    onClick = { tab = index },
                    shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                ) { Text(label) }
            }
        }
        val isTeam = tab == 1
        if (isTeam) BlockScreenshots()
        QrCodeImage(
            text = if (isTeam) teamText else entranceText,
            contentDescription = stringResource(if (isTeam) R.string.codes_team_description else R.string.codes_entrance_description, team.event.name),
            modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp),
        )
        Text(
            stringResource(R.string.codes_info, team.event.name, team.event.version, expiry),
            style = MaterialTheme.typography.bodyLarge,
        )
        if (isTeam) {
            GuestStatusCard(stringResource(R.string.codes_team_warning), StatusTone.WARNING)
            OutlinedButton(onClick = { sharingTeam = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.codes_team_share))
            }
            OutlinedButton(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.codes_new_version))
            }
        } else {
            Text(stringResource(R.string.codes_entrance_hint), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { onShareEntrance(entranceText) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.codes_share))
            }
        }
    }

    if (sharingTeam) {
        TeamShareDialog(
            onShare = {
                sharingTeam = false
                onShareTeam(teamText)
            },
            onDismiss = { sharingTeam = false },
        )
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.codes_new_version_title)) },
            text = { Text(stringResource(R.string.codes_new_version_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onNewVersion()
                }) { Text(stringResource(R.string.codes_new_version_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
}

/**
 * The team code is the event's master key: sharing it needs reading what that means and then
 * sliding all the way to unlock, so it never happens by a stray tap.
 */
@Composable
private fun TeamShareDialog(onShare: () -> Unit, onDismiss: () -> Unit) {
    var slide by rememberSaveable { mutableFloatStateOf(0f) }
    val unlocked = slide >= UNLOCKED_AT
    val slideLabel = stringResource(R.string.team_share_unlock)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.team_share_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.team_share_warning), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.team_share_slide), style = MaterialTheme.typography.titleSmall)
                Slider(
                    value = slide,
                    onValueChange = { slide = it },
                    // Letting go before the end snaps back, like a lock screen.
                    onValueChangeFinished = { if (slide < UNLOCKED_AT) slide = 0f },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = slideLabel },
                )
            }
        },
        confirmButton = {
            TextButton(enabled = unlocked, onClick = onShare) { Text(stringResource(R.string.team_share_send)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

private const val UNLOCKED_AT = 0.98f

/** The team code must never be captured: no screenshots, no recents preview while it is shown. */
@Composable
private fun BlockScreenshots() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Codes are read off this screen by other phones: keep it on and at full brightness meanwhile. */
@Composable
private fun KeepScreenBright() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val previous = window.attributes.screenBrightness
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
        onDispose {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window.attributes = window.attributes.apply { screenBrightness = previous }
        }
    }
}
