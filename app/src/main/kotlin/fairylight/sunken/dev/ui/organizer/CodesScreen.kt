package fairylight.sunken.dev.ui.organizer

import fairylight.sunken.dev.ui.common.screenTitle
import fairylight.sunken.dev.ui.common.StickyBar
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import android.content.pm.PackageManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.annotation.SuppressLint
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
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
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import fairylight.sunken.dev.ui.common.liveArea
import fairylight.sunken.dev.ui.common.announces
import androidx.compose.foundation.layout.height
import kotlinx.coroutines.delay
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
            nfcOn = rememberNfcOn(),
            onTurnOnNfc = { openNfcSettings(context) },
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
    /** Whether NFC is switched on; while it is off, nothing goes out and the popup says so. */
    nfcOn: Boolean = true,
    onTurnOnNfc: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var confirming by rememberSaveable { mutableStateOf(false) }
    var sharingTeam by rememberSaveable { mutableStateOf(false) }
    var confirmingNfc by rememberSaveable { mutableStateOf(false) }
    // The guest code goes by NFC whenever its tab is shown, until stopped while this screen is open.
    var guestByNfc by rememberSaveable { mutableStateOf(true) }
    // The team code goes by NFC only once confirmed, and only until stopped or the tab is left.
    var teamByNfc by rememberSaveable { mutableStateOf(false) }
    // Starting or stopping replaces the control pressed: keyboard and d-pad focus goes to the one in
    // its place. Touch, which TalkBack keeps, moves no focus; there the live regions say what changed.
    val nfcStart = remember { FocusRequester() }
    val nfcStop = remember { FocusRequester() }
    var nfcFocus by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(nfcFocus) {
        nfcFocus?.requestFocus()
        nfcFocus = null
    }
    // After Stop the popup is gone and its live region has nothing to say: an announcer line says
    // that sharing ended, then falls silent, so it leaves no stop for screen readers behind.
    // [stoppedOn] is the tab Stop was pressed on, until that is said or overtaken.
    var stoppedOn by remember { mutableStateOf<Int?>(null) }
    var nfcSaid by remember { mutableStateOf("") }
    val stoppedSaid = stringResource(R.string.codes_nfc_stopped)
    val entranceText = remember(team) { CodeFormat.encodeEntrance(EventKeys.entranceFor(team)) }
    val teamText = remember(team) { CodeFormat.encodeTeam(team) }
    val expiry = fairylight.sunken.dev.ui.team.dateAndTime(Instant.ofEpochMilli(team.event.expiresAtMillis).atZone(ZoneId.systemDefault()))
    val labels = listOf(stringResource(R.string.codes_entrance), stringResource(R.string.codes_team))

    val isTeam = tab == 1
    if (isTeam) BlockScreenshots()
    val byNfc = offerByNfc && if (isTeam) teamByNfc else guestByNfc
    // Sharing again or another tab overtakes it: the words go at once, never after the new state.
    LaunchedEffect(stoppedOn, byNfc, tab) {
        nfcSaid = ""
        if (stoppedOn == null) return@LaunchedEffect
        if (byNfc || tab != stoppedOn) {
            stoppedOn = null
            return@LaunchedEffect
        }
        delay(ANNOUNCE_SILENCE_MILLIS)
        nfcSaid = stoppedSaid
        delay(ANNOUNCE_HOLD_MILLIS)
        nfcSaid = ""
        stoppedOn = null
    }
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
    val startNfc = {
        if (isTeam) {
            confirmingNfc = true
        } else {
            guestByNfc = true
            nfcFocus = nfcStop
        }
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
                if (offerByNfc) {
                    NfcStartButton(startNfc, Modifier.focusRequester(nfcStart), enabled = !byNfc)
                }
                OutlinedButton(onClick = { confirming = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.codes_new_version))
                }
            }
        } else {
            // Secondary to "Go to event", the screen's one main button.
            FilledTonalButton(onClick = { onShareEntrance(entranceText) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.codes_share))
            }
        }
    }
    // Below the codes and their buttons, never over them: upright below everything, sideways below the tabs and buttons.
    val nfc = @Composable {
        if (offerByNfc) {
            NfcSlot(
                sharing = if (!byNfc) null else stringResource(if (isTeam) R.string.codes_nfc_team_on else R.string.codes_nfc_guest_on),
                nfcOn = nfcOn,
                onTurnOn = onTurnOnNfc,
                showStart = !isTeam,
                onStart = startNfc,
                onStop = {
                    if (isTeam) teamByNfc = false else guestByNfc = false
                    nfcFocus = nfcStart
                    stoppedOn = tab
                },
                said = nfcSaid,
                startFocus = nfcStart,
                stopFocus = nfcStop,
            )
        }
    }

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
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val side = maxHeight
                        Column(
                            Modifier.semantics { isTraversalGroup = true }.verticalScroll(rememberScrollState()).heightIn(min = side).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            tabs()
                            details()
                        }
                    }
                    nfc()
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    UprightCodes(room = maxHeight, tabs = tabs, code = code, details = details)
                }
                nfc()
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

    if (confirmingNfc) {
        TeamShareDialog(
            title = stringResource(R.string.codes_team_nfc_title),
            warning = stringResource(R.string.codes_team_nfc_warning),
            onShare = {
                confirmingNfc = false
                teamByNfc = true
                nfcFocus = nfcStop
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
 * Upright: the tabs, the code and the details one below the other in [room], scrolling when they do
 * not fit. The code is as wide as the screen allows but no taller than leaves it whole below the
 * tabs, so it shows in full without scrolling; never below its smallest readable size.
 */
@Composable
private fun UprightCodes(room: Dp, tabs: @Composable () -> Unit, code: @Composable (Modifier) -> Unit, details: @Composable () -> Unit) {
    Layout(
        contents = listOf(
            tabs,
            { code(Modifier) },
            { Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) { details() } },
        ),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    ) { (tabsPart, codePart, detailsPart), constraints ->
        val gap = 16.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val shownTabs = tabsPart.single().measure(loose)
        val byWidth = minOf(constraints.maxWidth, QR_MAX_SIZE.roundToPx())
        val byHeight = (room - 32.dp).roundToPx() - shownTabs.height - gap
        val size = minOf(byWidth, maxOf(byHeight, QR_MIN_SIZE.roundToPx()))
        val shownCode = codePart.single().measure(Constraints.fixed(size, size))
        val shownDetails = detailsPart.single().measure(loose)
        val height = shownTabs.height + gap + size + gap + shownDetails.height
        layout(constraints.maxWidth, maxOf(height, constraints.minHeight)) {
            shownTabs.place(0, 0)
            shownCode.place((constraints.maxWidth - size) / 2, shownTabs.height + gap)
            shownDetails.place(0, shownTabs.height + gap + size + gap)
        }
    }
}

/**
 * Where the code on screen is handed over by NFC, below it and its buttons: while the code goes out
 * ([sharing]: what goes), a popup with Stop, or, while NFC is off, one that says so and leads to
 * turning it on; otherwise, when [showStart], the button that starts it. Every form it takes is measured, so it keeps
 * the height of the tallest from the first frame on and nothing moves when one takes the place of
 * another. Screen readers hear the popup politely; the live region stays composed while the button
 * shows, so each popup is announced; [said] is what its announcer line says. [stopFocus] focuses
 * the popup's button.
 */
@Composable
private fun NfcSlot(
    sharing: String?,
    nfcOn: Boolean,
    showStart: Boolean,
    onTurnOn: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    startFocus: FocusRequester,
    stopFocus: FocusRequester,
    said: String,
) {
    val stop = NfcAction(stringResource(R.string.codes_nfc_stop), stringResource(R.string.codes_nfc_stop_description), onStop)
    val turnOn = NfcAction(stringResource(R.string.codes_nfc_turn_on), stringResource(R.string.codes_nfc_turn_on_description), onTurnOn)
    val forms = listOf(
        stringResource(R.string.codes_nfc_guest_on) to stop,
        stringResource(R.string.codes_nfc_team_on) to stop,
        stringResource(R.string.codes_nfc_off) to turnOn,
    )
    Layout(
        contents = listOf(
            {
                Box {
                    Box(Modifier.liveArea()) {
                        when {
                            sharing == null -> if (showStart) NfcStartButton(onStart, Modifier.focusRequester(startFocus))
                            nfcOn -> NfcPopup(sharing, stop, stopFocus)
                            else -> NfcPopup(stringResource(R.string.codes_nfc_off), turnOn, stopFocus)
                        }
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).announces(said))
                }
            },
            {
                // Measured only: never placed, never read.
                forms.forEach { (text, action) -> Box(Modifier.clearAndSetSemantics {}) { NfcPopup(text, action) } }
                Box(Modifier.clearAndSetSemantics {}) { NfcStartButton(onClick = {}) }
            },
        ),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
    ) { (shownPart, formParts), constraints ->
        val loose = constraints.copy(minHeight = 0)
        val tallest = formParts.maxOf { it.measure(loose).height }
        val shown = shownPart.single().measure(loose)
        val height = maxOf(tallest, shown.height)
        layout(constraints.maxWidth, height) { shown.place(0, (height - shown.height) / 2) }
    }
}

/** The popup's one button: [label] on show, [description] for screen readers. */
private class NfcAction(val label: String, val description: String, val onClick: () -> Unit)

/** What goes out by NFC right now, or that NFC is off ([text]), with its [action], which [focus] can focus. */
@Composable
private fun NfcPopup(text: String, action: NfcAction, focus: FocusRequester? = null) {
    Snackbar(
        action = {
            TextButton(
                onClick = action.onClick,
                colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                modifier = (if (focus != null) Modifier.focusRequester(focus) else Modifier).semantics { contentDescription = action.description },
            ) { Text(action.label) }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Filled.Share, contentDescription = null)
            Text(text)
        }
    }
}

@Composable
private fun NfcStartButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth()) {
        Text(stringResource(R.string.codes_nfc_start))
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

/** Whether NFC is switched on, kept up to date while the screen is in front. */
@Composable
private fun rememberNfcOn(): Boolean {
    val context = LocalContext.current
    val adapter = remember(context) { NfcAdapter.getDefaultAdapter(context) }
    var on by remember { mutableStateOf(adapter?.isEnabled == true) }
    LifecycleResumeEffect(adapter) {
        on = adapter?.isEnabled == true
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                on = intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, NfcAdapter.STATE_OFF) == NfcAdapter.STATE_ON
            }
        }
        // Sent by the NFC stack, a privileged app rather than the system itself, so only an exported
        // receiver hears it; it is a protected broadcast, which no other app can send.
        ContextCompat.registerReceiver(context, receiver, IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        onPauseOrDispose { context.unregisterReceiver(receiver) }
    }
    return on
}

/**
 * Where "Turn on" leads on Android [sdk], best first: from Android 10 on the NFC panel over the app,
 * then the NFC settings, then, as some phones have neither, the wireless settings.
 */
@SuppressLint("InlinedApi") // The panel's action is a string compiled in, offered only from Android 10 on.
internal fun nfcSwitches(sdk: Int = Build.VERSION.SDK_INT): List<Intent> = buildList {
    if (sdk >= Build.VERSION_CODES.Q) add(Intent(Settings.Panel.ACTION_NFC))
    add(Intent(Settings.ACTION_NFC_SETTINGS))
    add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
}

/** The first of [nfcSwitches] this phone has. */
private fun openNfcSettings(context: Context) {
    for (switch in nfcSwitches()) {
        try {
            context.startActivity(switch)
            return
        } catch (_: ActivityNotFoundException) {
            // Not on this phone: the next one.
        }
    }
}

/** How long the NFC announcer line is silent before it speaks, so the same words again are said again. */
private const val ANNOUNCE_SILENCE_MILLIS = 500L

/** How long the NFC announcer line holds its words: long enough for screen readers to pick them up. */
private const val ANNOUNCE_HOLD_MILLIS = 2_000L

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
