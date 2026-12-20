package fairylight.sunken.dev.ui.guest

import fairylight.sunken.dev.ui.common.screenTitle
import androidx.compose.ui.semantics.heading
import fairylight.sunken.dev.ui.common.transparentBarColors
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.alpha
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
import fairylight.sunken.dev.guest.GuestWarning

/** Where a guest goes for help in person: tonight's [helpPoint], or anyone from the team when there is none. */
@Composable
fun goForHelp(helpPoint: String?): String =
    helpPoint?.let { stringResource(R.string.guest_go_to_help_point, it) } ?: stringResource(R.string.guest_find_team)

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
    /** What the mesh still needs; anything but READY is part of the warning, whose fix calls [onFixSetup]. */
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
    /** A team phone is finding this phone by UWB; shown as one quiet line, never announced. */
    beingFound: Boolean = false,
    /** Tonight's help point, where the warning sends the guest when the team cannot be reached or does not answer. */
    helpPoint: String? = null,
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
        val title: (@Composable () -> Unit)? = eventName?.let { name ->
            {
                // The page's title, read as one heading: tonight's event.
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }) {
                    Text(stringResource(R.string.guest_welcome_to), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(name, style = MaterialTheme.typography.headlineMedium)
                }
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
        // Setup and call problems are one message (GuestWarning), never two warnings at once.
        val warning = GuestWarning.of(setupStep, alert)
        val helpSentence = goForHelp(helpPoint)
        val warningText = warning?.texts?.map { if (it == warning.callText) stringResource(it, helpSentence) else stringResource(it) }?.joinToString(" ")
        val wristInfo = when {
            alert.phase == GuestPhase.IDLE -> null
            ui.wristNumberSent -> stringResource(sentText(ui.identity))
            !ui.canAddWristNumber -> stringResource(R.string.wrist_needs_code)
            else -> null
        }
        val hasStatus = listOfNotNull(phaseText, takenBack, noCode, warningText, wristInfo).isNotEmpty()
        val asksForWrist = alert.phase != GuestPhase.IDLE && wristInfo == null
        // Everything but the title and the firefly, left-aligned under the firefly (beside it when
        // held sideways), the team's messages first, so they stay in view also during a call. Its
        // messages, the warning too, are the page's one live region, always there, so each status
        // is announced, also the first; the team's messages (announced by their own card), the
        // scan card and the wristband field are not part of it.
        val below = @Composable {
            val hasAlerts = publicAlerts.isNotEmpty()
            Column(Modifier.fillMaxWidth()) {
                PublicAlerts(publicAlerts)
                if (onScanCode != null) Box(if (hasAlerts) Modifier.padding(top = STATUS_GAP) else Modifier) { ScanCodeCard(onScanCode) }
                Column(
                    Modifier.fillMaxWidth()
                        .then(if ((onScanCode != null || hasAlerts) && hasStatus) Modifier.padding(top = STATUS_GAP) else Modifier)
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
                    if (warning != null && warningText != null) {
                        if (warning.fixable) {
                            WarningBanner(warningText, actionLabel = stringResource(R.string.banner_fix), onAction = onFixSetup, inLiveArea = true)
                        } else {
                            WarningBanner(warningText, inLiveArea = true)
                        }
                    }
                    wristInfo?.let { GuestStatusCard(it, StatusTone.INFO, inLiveArea = true) }
                }
                // Laid out during a call also while hidden, so the wristband field does not move when it appears.
                if (beingFound || alert.phase != GuestPhase.IDLE) {
                    Text(
                        stringResource(R.string.guest_being_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(top = STATUS_GAP)
                            .then(if (beingFound) Modifier else Modifier.alpha(0f).clearAndSetSemantics {}),
                    )
                }
                if (asksForWrist) {
                    WristNumberField(
                        onSubmit = onWristNumberSubmitted,
                        modifier = Modifier.fillMaxWidth().then(if (onScanCode != null || hasStatus || hasAlerts) Modifier.padding(top = STATUS_GAP) else Modifier),
                        identity = ui.identity,
                        initial = myName,
                    )
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val room = maxHeight
        if (maxWidth > maxHeight) {
            // Held sideways: the firefly centred on one side at its full size, the page beside it.
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = room),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { firefly() }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = room).padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(PAGE_GAP),
                ) {
                    if (guideBeside) guide?.invoke()
                    title?.invoke()
                    below()
                }
            }
        } else {
            UprightPage(
                room = room,
                title = title,
                firefly = firefly,
                below = below,
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            )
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

/**
 * The guest home held upright: [title] at the top, the firefly centred in the room left above
 * [STATUS_SPACE] (on tall screens at most [MAX_AIR] more than it needs), everything else [below]
 * it. The firefly's place depends only on the screen, the text size and the title, never on what
 * shows below it, so nothing that comes or goes moves it.
 */
@Composable
private fun UprightPage(
    room: Dp,
    title: (@Composable () -> Unit)?,
    firefly: @Composable () -> Unit,
    below: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf({ if (title != null) title() }, firefly, below), modifier = modifier) { (titles, fireflies, belows), constraints ->
        val width = constraints.maxWidth
        val fill = Constraints.fixedWidth(width)
        val gap = PAGE_GAP.roundToPx()
        val titlePlaced = titles.map { it.measure(fill) }
        val titleHeight = titlePlaced.sumOf { it.height }.let { if (it > 0) it + gap else 0 }
        val fireflyPlaced = fireflies.map { it.measure(fill) }
        val fireflyHeight = fireflyPlaced.maxOfOrNull { it.height } ?: 0
        val free = room.roundToPx() - titleHeight - STATUS_SPACE.roundToPx() - 2 * gap
        val fireflyRoom = maxOf(fireflyHeight, minOf(free, fireflyHeight + MAX_AIR.roundToPx()))
        val belowPlaced = belows.map { it.measure(fill) }
        val belowTop = titleHeight + fireflyRoom + gap
        // At least as tall as offered: a smaller page would be centred in a full-screen parent and move.
        layout(width, maxOf(belowTop + belowPlaced.sumOf { it.height } + gap, constraints.minHeight)) {
            var y = 0
            for (placeable in titlePlaced) {
                placeable.placeRelative(0, y)
                y += placeable.height
            }
            fireflyPlaced.forEach { it.placeRelative(0, titleHeight + (fireflyRoom - it.height) / 2) }
            y = belowTop
            for (placeable in belowPlaced) {
                placeable.placeRelative(0, y)
                y += placeable.height
            }
        }
    }
}

/** Between the title, the firefly and what is below it. */
private val PAGE_GAP = 16.dp

/** Between the cards of the status area. */
private val STATUS_GAP = 16.dp

/** Most room around the firefly beyond its own height, so on tall screens what is below it stays in view. */
private val MAX_AIR = 300.dp

/** Room for the status cards below the firefly, kept free of it even while nothing is open. */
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
