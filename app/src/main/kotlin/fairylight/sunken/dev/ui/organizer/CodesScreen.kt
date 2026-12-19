package fairylight.sunken.dev.ui.organizer

import fairylight.sunken.dev.ui.common.screenTitle
import fairylight.sunken.dev.ui.common.StickyBar
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.content.pm.PackageManager
import android.view.WindowManager
import fairylight.sunken.dev.nfc.NfcInvite
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import fairylight.sunken.dev.ui.common.liveArea
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.isTraversalGroup
import fairylight.sunken.dev.ui.codes.QR_MIN_SIZE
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
import androidx.compose.material3.FilledTonalButton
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
import fairylight.sunken.dev.ui.common.SlideToConfirm
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import fairylight.sunken.dev.ui.common.WarningBanner
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** No code needs more room than this to be read. */
private val QR_MAX_SIZE = 480.dp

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
                modifier = Modifier.screenTitle(stringResource(R.string.codes_title)),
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
            StickyBar {
                Button(onClick = onGoToEvent, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.codes_go_to_event)) }
            }
        },
    ) { padding ->
        CodesContent(
            team = team,
            onShareEntrance = { shareEntranceQr(context, it, shareTitle, resources.getString(R.string.share_code_message, team.event.name, it)) },
            onNewVersion = onNewVersion,
            modifier = Modifier.padding(padding),
            onShareTeam = { shareTeamQr(context, it, teamShareTitle, resources.getString(R.string.team_share_message, team.event.name)) },
            offerByNfc = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION) },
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
    /** Whether this phone can hand over the code on screen by NFC (host card emulation). */
    offerByNfc: Boolean = false,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var sharingTeam by rememberSaveable { mutableStateOf(false) }
    var confirmingNfc by rememberSaveable { mutableStateOf(false) }
    // The guest code goes by NFC whenever its tab is shown, until stopped while this screen is open.
    var guestByNfc by rememberSaveable { mutableStateOf(true) }
    // The team code goes by NFC only once confirmed, and only until stopped or the tab is left.
    var teamByNfc by rememberSaveable { mutableStateOf(false) }
    // The NFC popup's height, kept once measured: the scrolling content leaves this much room at its
    // end, so its last button scrolls clear of the popup, whether the popup shows or not.
    var nfcPopupHeight by remember { mutableStateOf(0.dp) }
    val entranceText = remember(team) { CodeFormat.encodeEntrance(EventKeys.entranceFor(team)) }
    val teamText = remember(team) { CodeFormat.encodeTeam(team) }
    val expiry = fairylight.sunken.dev.ui.team.dateAndTime(Instant.ofEpochMilli(team.event.expiresAtMillis).atZone(ZoneId.systemDefault()))
    val labels = listOf(stringResource(R.string.codes_entrance), stringResource(R.string.codes_team))

    val isTeam = tab == 1
    if (isTeam) BlockScreenshots()
    val byNfc = offerByNfc && if (isTeam) teamByNfc else guestByNfc
    if (offerByNfc) {
        // The public guest code while it is on screen; the team code only after its warning and slide.
        val offered = if (!byNfc) null else if (isTeam) teamText else entranceText
        // Only while the screen is in front: in the background the phone must not hand out codes.
        LifecycleResumeEffect(offered) {
            NfcInvite.offered = offered
            onPauseOrDispose { NfcInvite.offered = null }
        }
    }
    val tabs = @Composable {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = tab == index,
                    onClick = {
                        tab = index
                        teamByNfc = false
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, labels.size),
                    icon = {},
                ) { Text(label) }
            }
        }
    }
    val code = @Composable { codeModifier: Modifier ->
        QrCodeImage(
            text = if (isTeam) teamText else entranceText,
            contentDescription = stringResource(if (isTeam) R.string.codes_team_description else R.string.codes_entrance_description, team.event.name),
            modifier = codeModifier,
        )
    }
    val details = @Composable {
        Text(
            stringResource(R.string.codes_info, team.event.version, expiry),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isTeam) {
            WarningBanner(stringResource(R.string.codes_team_warning))
            // One tight group, like the tools on the More tab.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { sharingTeam = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.codes_team_share))
                }
                if (offerByNfc && !teamByNfc) {
                    OutlinedButton(onClick = { confirmingNfc = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.codes_nfc_start))
                    }
                }
                OutlinedButton(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.codes_new_version))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                // Secondary to "Go to event", the screen's one main button.
                FilledTonalButton(onClick = { onShareEntrance(entranceText) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.codes_share))
                }
                if (offerByNfc && !guestByNfc) {
                    OutlinedButton(onClick = { guestByNfc = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.codes_nfc_start))
                    }
                }
            }
        }
    }
    val density = LocalDensity.current
    val nfcPopup = @Composable { popupModifier: Modifier ->
        NfcPopup(
            text = if (!byNfc) null else stringResource(if (isTeam) R.string.codes_nfc_team_on else R.string.codes_nfc_guest_on),
            onStop = { if (isTeam) teamByNfc = false else guestByNfc = false },
            modifier = popupModifier.padding(16.dp).onSizeChanged { if (it.height > 0) nfcPopupHeight = with(density) { it.height.toDp() } },
        )
    }
    val belowContent = if (nfcPopupHeight > 0.dp) 16.dp + nfcPopupHeight + 16.dp else 16.dp

    BoxWithConstraints(modifier.fillMaxSize()) {
        val room = maxHeight
        if (maxWidth > maxHeight) {
            // Held sideways: the whole code as large as the height allows, everything else beside it.
            // Only below its smallest readable size does the code's side scroll.
            val codeSize = minOf(room - 32.dp, maxWidth / 2, QR_MAX_SIZE).coerceAtLeast(QR_MIN_SIZE)
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.semantics { isTraversalGroup = true }.verticalScroll(rememberScrollState()).heightIn(min = room).padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                ) { code(Modifier.size(codeSize)) }
                // The popup floats over this side only, never over the code.
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Column(
                        Modifier.semantics { isTraversalGroup = true }.verticalScroll(rememberScrollState()).heightIn(min = room)
                            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = belowContent),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        tabs()
                        details()
                    }
                    nfcPopup(Modifier.align(Alignment.BottomCenter))
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = belowContent),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                tabs()
                code(Modifier.fillMaxWidth().widthIn(max = QR_MAX_SIZE))
                details()
            }
            nfcPopup(Modifier.align(Alignment.BottomCenter))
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

    if (confirmingNfc) {
        TeamShareDialog(
            title = stringResource(R.string.codes_team_nfc_title),
            warning = stringResource(R.string.codes_team_nfc_warning),
            onShare = {
                confirmingNfc = false
                teamByNfc = true
            },
            onDismiss = { confirmingNfc = false },
        )
    }

    if (confirming) {
        NewVersionDialog(
            onCreate = {
                confirming = false
                onNewVersion()
            },
            onDismiss = { confirming = false },
        )
    }
}

/**
 * Floats at the bottom while the code on screen goes by NFC ([text]; null: hidden), with Stop. It
 * lies over the content rather than in it, so nothing moves when it comes and goes. Screen readers
 * hear it politely; its live region stays composed while hidden, so each appearance is announced.
 */
@Composable
private fun NfcPopup(text: String?, onStop: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.liveArea()) {
        if (text != null) {
            Snackbar(
                action = {
                    val stopLabel = stringResource(R.string.codes_nfc_stop_description)
                    TextButton(
                        onClick = onStop,
                        colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                        modifier = Modifier.semantics { contentDescription = stopLabel },
                    ) { Text(stringResource(R.string.codes_nfc_stop)) }
                },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Text(text)
                }
            }
        }
    }
}

/**
 * The team code is the event's master key: sharing it needs reading what that means and then
 * sliding the handle all the way to the end, so it never happens by a stray tap.
 */
@Composable
private fun TeamShareDialog(
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.team_share_title),
    warning: String = stringResource(R.string.team_share_warning),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(warning, style = MaterialTheme.typography.bodyLarge)
                SlideToConfirm(stringResource(R.string.team_share_slide), onConfirmed = onShare)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

/**
 * A new team code version cuts every team phone that does not scan it off the team's messages,
 * and cannot be undone: reading what that means and sliding all the way comes first.
 */
@Composable
private fun NewVersionDialog(onCreate: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.codes_new_version_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.codes_new_version_text), style = MaterialTheme.typography.bodyLarge)
                SlideToConfirm(stringResource(R.string.codes_new_version_slide), onConfirmed = onCreate)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
    )
}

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
