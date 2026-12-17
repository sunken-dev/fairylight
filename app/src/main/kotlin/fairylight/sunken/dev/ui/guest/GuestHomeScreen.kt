package fairylight.sunken.dev.ui.guest

import fairylight.sunken.dev.ui.common.screenTitle
import androidx.compose.ui.semantics.heading
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.GuestPhase
import fairylight.core.ShownPublicAlert
import androidx.compose.ui.semantics.semantics
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.theme.card
import fairylight.sunken.dev.ui.common.WarningBanner
import fairylight.sunken.dev.ui.common.liveArea
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.ui.setup.SetupBanner
import fairylight.sunken.dev.ui.setup.setupBannerText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuestHomeScreen(
    ui: GuestUi,
    practiceBanner: Boolean,
    onBulbTriggered: () -> Unit,
    onWristNumberSubmitted: (String) -> Unit,
    onOpenSettings: (() -> Unit)?,
    onClose: (() -> Unit)? = null,
    onScanCode: (() -> Unit)? = null,
    /** What the mesh still needs; anything but READY shows the setup banner, whose fix calls [onFixSetup]. */
    setupStep: SetupStep = SetupStep.READY,
    onFixSetup: () -> Unit = {},
    /** The practice guide, at the top under the title, or beside the firefly when wider than tall; give it a steady height (TallestOf) so nothing moves. */
    guide: (@Composable () -> Unit)? = null,
    /** Name and pronouns from Settings, offered as the name after calling. */
    myName: String? = null,
    /** Verified public alerts from the team, newest first. */
    publicAlerts: List<ShownPublicAlert> = emptyList(),
    /** Tonight's event, greeted above the firefly once the guest has scanned its code. */
    eventName: String? = null,
    /** "I'm okay now": takes back an open call; offered inside the call's status card, never required. */
    onImOkay: (() -> Unit)? = null,
) {
    var confirmOkay by rememberSaveable { mutableStateOf(false) }
    val alert = ui.alert
    val open = alert.phase == GuestPhase.SENT || alert.phase == GuestPhase.RECEIVED
    val canCall = !open || alert.showFallback
    val prefix = if (practiceBanner) stringResource(R.string.practice_prefix) else null
    // Held sideways the guide sits beside the firefly instead of taking the little height there is.
    BoxWithConstraints {
    val guideBeside = guide != null && maxWidth > maxHeight
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                colors = transparentBarColors(),
                modifier = Modifier.screenTitle(stringResource(R.string.app_name)),
                    title = { if (practiceBanner) PracticeTitle() else Text(stringResource(R.string.app_name)) },
                    navigationIcon = {
                        if (onClose != null) {
                            IconButton(onClick = onClose) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.practice_close))
                            }
                        }
                    },
                    actions = {
                        if (onOpenSettings != null) {
                            IconButton(onClick = onOpenSettings) {
                                Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                            }
                        }
                    },
                )
                if (guide != null && !guideBeside) Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { guide() }
            }
        },
    ) { padding ->
        var bannerHeight by remember { mutableIntStateOf(0) }
        var statusHeight by remember { mutableIntStateOf(0) }
        val reducedMotion = LocalReducedMotion.current
        val setupProblem = setupBannerText(setupStep) != null
        val header = @Composable {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (eventName != null) {
                    Column(Modifier.semantics(mergeDescendants = true) { heading() }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.guest_welcome_to), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(eventName, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    }
                }
                // The setup warning's live region is always there, so a problem that comes up is announced too.
                Box(Modifier.then(if (setupProblem && eventName != null) Modifier.padding(top = HEADER_GAP) else Modifier).liveArea()) {
                    SetupBanner(setupStep, onFix = onFixSetup, inLiveArea = true)
                }
                val above = eventName != null || setupProblem
                PublicAlertCarousel(publicAlerts, if (above) Modifier.padding(top = HEADER_GAP) else Modifier)
            }
        }
        val firefly = @Composable {
            BulbButton(onTriggered = onBulbTriggered, enabled = canCall, caption = {
                Text(
                    stringResource(R.string.bulb_label),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                )
            })
        }
        val phaseText = stateText(alert.phase)?.let { (text, tone) -> stringResource(text) to tone }
        val takenBack = (alert.phase == GuestPhase.IDLE && alert.cancelledAtMillis != null).thenText(R.string.guest_okay_sent)
        val noCode = (open && !alert.hasEventCode).thenText(R.string.guest_no_code)
        val fallback = alert.showFallback.thenText(R.string.guest_fallback)
        val noPeers = alert.noPeersNearby.thenText(R.string.guest_no_peers)
        val wristInfo = when {
            alert.phase == GuestPhase.IDLE -> null
            ui.wristNumberSent -> stringResource(sentText(ui.identity))
            !ui.canAddWristNumber -> stringResource(R.string.wrist_needs_code)
            else -> null
        }
        val hasStatus = listOfNotNull(phaseText, takenBack, noCode, fallback, noPeers, wristInfo).isNotEmpty()
        val asksForWrist = alert.phase != GuestPhase.IDLE && wristInfo == null
        // The status area is reserved from the start ([modifier] gives it its room). Its messages
        // are one live region that is always there, so each status is announced, also the first;
        // the scan card and the wristband field around it are not messages and stay outside.
        val status = @Composable { modifier: Modifier ->
            Column(modifier.fillMaxWidth()) {
                if (onScanCode != null) ScanCodeCard(onScanCode)
                Column(
                    Modifier.fillMaxWidth()
                        .then(if (onScanCode != null && hasStatus) Modifier.padding(top = STATUS_GAP) else Modifier)
                        .liveArea(
                            if (alert.phase == GuestPhase.COMING || alert.showFallback) LiveRegionMode.Assertive else LiveRegionMode.Polite,
                            prefix = prefix.takeIf { hasStatus },
                        ),
                    verticalArrangement = Arrangement.spacedBy(STATUS_GAP),
                ) {
                    phaseText?.let { (text, tone) ->
                        GuestStatusCard(
                            text = text,
                            tone = tone,
                            inLiveArea = true,
                            action = onImOkay?.takeIf { alert.canCancel }?.let { { TextButton(onClick = { confirmOkay = true }) { Text(stringResource(R.string.guest_im_okay)) } } },
                        )
                    }
                    takenBack?.let { GuestStatusCard(it, StatusTone.GOOD, inLiveArea = true) }
                    noCode?.let { GuestStatusCard(it, StatusTone.INFO, inLiveArea = true) }
                    fallback?.let { WarningBanner(it, inLiveArea = true) }
                    noPeers?.let { WarningBanner(it, inLiveArea = true) }
                    wristInfo?.let { GuestStatusCard(it, StatusTone.INFO, inLiveArea = true) }
                }
                if (asksForWrist) {
                    WristNumberField(
                        onSubmit = onWristNumberSubmitted,
                        modifier = Modifier.fillMaxWidth().then(if (onScanCode != null || hasStatus) Modifier.padding(top = STATUS_GAP) else Modifier),
                        identity = ui.identity,
                        initial = myName,
                    )
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val room = maxHeight
        if (maxWidth > maxHeight) {
            // Held sideways: the firefly keeps its full size on one side, everything else beside it.
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = room),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { firefly() }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = room).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    if (guideBeside) guide?.invoke()
                    header()
                    status(Modifier.heightIn(min = STATUS_MIN_HEIGHT))
                }
            }
        } else {
        // The firefly keeps one place: centred in the space above a status area that is reserved
        // from the start. Status cards fade in and out inside that area, so nothing ever slides.
        val density = LocalDensity.current
        // Only when more status shows than the reserved room does the firefly's space shrink, smoothly.
        val statusRoom = maxOf(STATUS_SPACE, with(density) { statusHeight.toDp() })
        val target = (room - with(density) { bannerHeight.toDp() } - statusRoom - 48.dp).coerceAtLeast(0.dp)
        val free by animateDpAsState(target, if (reducedMotion) snap() else tween(300), label = "firefly space")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().onSizeChanged { bannerHeight = it.height }) { header() }
            Box(Modifier.fillMaxWidth().heightIn(min = free), contentAlignment = Alignment.Center) { firefly() }
            status(Modifier.heightIn(min = STATUS_SPACE).onSizeChanged { statusHeight = it.height })
        }
        }
        }
    }
    }
    if (confirmOkay && onImOkay != null) {
        AlertDialog(
            onDismissRequest = { confirmOkay = false },
            title = { Text(stringResource(R.string.guest_okay_title)) },
            text = { Text(stringResource(R.string.guest_okay_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmOkay = false
                    onImOkay()
                }) { Text(stringResource(R.string.guest_okay_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmOkay = false }) { Text(stringResource(R.string.guest_okay_keep)) } },
        )
    }
}

@Composable
private fun Boolean.thenText(text: Int): String? = if (this) stringResource(text) else null

/** Between the welcome, the setup warning and the public messages at the top. */
private val HEADER_GAP = 12.dp

/** Between the cards of the status area. */
private val STATUS_GAP = 16.dp

/** Room for one status card beside the firefly, reserved even while nothing is open. */
private val STATUS_MIN_HEIGHT = 56.dp

/** Room for the status cards below the firefly, reserved even while nothing is open. */
private val STATUS_SPACE = 200.dp

private fun sentText(identity: GuestIdentity): Int = when (identity) {
    GuestIdentity.NAME -> R.string.name_sent
    GuestIdentity.WRIST_NUMBER -> R.string.wrist_sent
    GuestIdentity.NAME_OR_NUMBER -> R.string.name_or_number_sent
}

private fun stateText(phase: GuestPhase): Pair<Int, StatusTone>? = when (phase) {
    GuestPhase.IDLE -> null
    GuestPhase.SENT -> R.string.guest_state_sent to StatusTone.PROGRESS
    GuestPhase.RECEIVED -> R.string.guest_state_received to StatusTone.PROGRESS
    GuestPhase.COMING -> R.string.guest_state_coming to StatusTone.GOOD
}

@Composable
private fun ScanCodeCard(onScan: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.guest_scan_hint), style = MaterialTheme.typography.bodyLarge)
            FilledTonalButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.guest_scan_action)) }
        }
    }
}
