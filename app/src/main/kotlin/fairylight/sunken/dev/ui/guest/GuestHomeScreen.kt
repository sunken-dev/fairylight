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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.GuestAlertState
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
    // Kept here, not in the field, so what is typed stays when turning the phone moves the field.
    var wristTyped by rememberSaveable { mutableStateOf<String?>(null) }
    val wristValue = wristTyped ?: if (ui.identity.allowsName) ui.identity.limit(myName ?: "") else ""
    val alert = ui.alert
    val open = alert.phase == GuestPhase.SENT || alert.phase == GuestPhase.RECEIVED
    val canCall = !open || alert.showFallback
    val prefix = if (practiceBanner) stringResource(R.string.practice_prefix) else null
    // Held sideways the guide sits beside the firefly instead of taking the little height there is.
    BoxWithConstraints {
    val sideways = maxWidth > maxHeight
    val guideBeside = guide != null && sideways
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
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val gap = if (sideways) COMPACT_GAP else STATUS_GAP
        val title: (@Composable () -> Unit)? = eventName?.let { name ->
            {
                // The page's title, read as one heading: tonight's event.
                Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() }) {
                    Text(
                        stringResource(R.string.guest_welcome_to),
                        style = if (sideways) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(name, style = if (sideways) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
                }
            }
        }
        val firefly = @Composable {
            BulbButton(onTriggered = onBulbTriggered, enabled = canCall, caption = {
                Text(
                    stringResource(R.string.bulb_label),
                    style = if (sideways) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                )
            })
        }
        @Composable
        fun status(shown: GuestAlertState, step: SetupStep, teamMessages: List<ShownPublicAlert>, found: Boolean, wristSent: Boolean, offersOkay: Boolean, measuredOnly: Boolean = false) {
            StatusArea(
                alert = shown,
                setupStep = step,
                publicAlerts = teamMessages,
                beingFound = found,
                wristNumberSent = wristSent,
                offersOkay = offersOkay,
                identity = ui.identity,
                canAddWristNumber = ui.canAddWristNumber,
                helpPoint = helpPoint,
                prefix = prefix,
                gap = gap,
                wristValue = wristValue,
                onWristValueChange = { wristTyped = it },
                measuredOnly = measuredOnly,
                onScanCode = onScanCode,
                onFixSetup = onFixSetup,
                onAskOkay = { confirmOkay = true },
                onWristNumberSubmitted = onWristNumberSubmitted,
            )
        }
        val below = @Composable {
            status(shown = alert, step = setupStep, teamMessages = publicAlerts, found = beingFound, wristSent = ui.wristNumberSent, offersOkay = onImOkay != null && alert.canCancel)
        }
        if (sideways) {
            // Held sideways: the firefly centred on one side, as large as the height allows; the page
            // beside it gets the larger share of the width, so its text needs fewer lines.
            val pageHeight = maxHeight
            val fireflySide = (maxWidth * FIREFLY_SHARE).coerceAtLeast(MIN_FIREFLY_SIDE).coerceAtMost((maxWidth - SIDE_MARGIN * 2 - SIDE_SPACING) / 2)
            Row(Modifier.fillMaxSize().padding(horizontal = SIDE_MARGIN), horizontalArrangement = Arrangement.spacedBy(SIDE_SPACING)) {
                // The title sits above the firefly, so the page beside it keeps its height for the alert.
                FireflyPage(
                    room = pageHeight,
                    title = title,
                    firefly = firefly,
                    below = {},
                    plainAlert = {},
                    usualAlert = {},
                    gap = COMPACT_GAP,
                    modifier = Modifier.width(fireflySide).fillMaxHeight().verticalScroll(rememberScrollState()),
                )
                // Scrolls only as a last resort, when the page is taller than the screen even so.
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = COMPACT_GAP),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    if (guideBeside) guide?.invoke()
                    below()
                }
            }
        } else {
            // What shows below the firefly during a usual alert, measured but never shown. It follows
            // the guest's event code: guests with the code (nearly all) keep no room for the no-code
            // card; a guest without it who scans the code during an alert sees the firefly grow.
            @Composable
            fun measuredAlert(noPeersNearby: Boolean, found: Boolean) = Box(Modifier.clearAndSetSemantics {}) {
                status(
                    shown = GuestAlertState(phase = GuestPhase.SENT, noPeersNearby = noPeersNearby, hasEventCode = alert.hasEventCode),
                    step = SetupStep.READY,
                    teamMessages = emptyList(),
                    found = found,
                    wristSent = false,
                    offersOkay = onImOkay != null,
                    measuredOnly = true,
                )
            }
            FireflyPage(
                room = maxHeight,
                title = title,
                firefly = firefly,
                below = below,
                plainAlert = { measuredAlert(noPeersNearby = false, found = false) },
                usualAlert = { measuredAlert(noPeersNearby = true, found = true) },
                gap = PAGE_GAP,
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

/**
 * Everything but the title and the firefly, left-aligned under the firefly (beside it when held
 * sideways), the team's messages first, so they stay in view also during an alert. Its messages,
 * the warning too, are the page's one live region, always there, so each status is announced, also
 * the first; the team's messages (announced by their own card), the scan card, the wristband field
 * and the quiet line that someone is finding the guest are not part of it. That line comes last,
 * so nothing moves when it comes or goes.
 */
@Composable
private fun StatusArea(
    alert: GuestAlertState,
    setupStep: SetupStep,
    publicAlerts: List<ShownPublicAlert>,
    beingFound: Boolean,
    wristNumberSent: Boolean,
    offersOkay: Boolean,
    identity: GuestIdentity,
    canAddWristNumber: Boolean,
    helpPoint: String?,
    prefix: String?,
    gap: Dp,
    wristValue: String,
    onWristValueChange: (String) -> Unit,
    measuredOnly: Boolean,
    onScanCode: (() -> Unit)?,
    onFixSetup: () -> Unit,
    onAskOkay: () -> Unit,
    onWristNumberSubmitted: (String) -> Unit,
) {
    val open = alert.phase == GuestPhase.SENT || alert.phase == GuestPhase.RECEIVED
    val phaseText = stateText(alert.phase)?.let { (text, tone) -> stringResource(text) to tone }
    val takenBack = (alert.phase == GuestPhase.IDLE && alert.cancelledAtMillis != null).thenText(R.string.guest_okay_sent)
    val noCode = (open && !alert.hasEventCode).thenText(R.string.guest_no_code)
    // Setup and alert problems are one message (GuestWarning), never two warnings at once.
    val warning = GuestWarning.of(setupStep, alert)
    val helpSentence = goForHelp(helpPoint)
    val warningText = warning?.texts?.map { if (it == warning.callText) stringResource(it, helpSentence) else stringResource(it) }?.joinToString(" ")
    val wristInfo = when {
        alert.phase == GuestPhase.IDLE -> null
        wristNumberSent -> stringResource(sentText(identity))
        !canAddWristNumber -> stringResource(R.string.wrist_needs_code)
        else -> null
    }
    val hasStatus = listOfNotNull(phaseText, takenBack, noCode, warningText, wristInfo).isNotEmpty()
    val asksForWrist = alert.phase != GuestPhase.IDLE && wristInfo == null
    val hasAlerts = publicAlerts.isNotEmpty()
    Column(Modifier.fillMaxWidth()) {
        PublicAlerts(publicAlerts)
        if (onScanCode != null) Box(if (hasAlerts) Modifier.padding(top = gap) else Modifier) { ScanCodeCard(onScanCode) }
        Column(
            Modifier.fillMaxWidth()
                .then(if ((onScanCode != null || hasAlerts) && hasStatus) Modifier.padding(top = gap) else Modifier)
                .liveArea(
                    if (alert.phase == GuestPhase.COMING || alert.showFallback) LiveRegionMode.Assertive else LiveRegionMode.Polite,
                    prefix = prefix.takeIf { hasStatus },
                ),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            phaseText?.let { (text, tone) ->
                GuestStatusCard(
                    text = text,
                    tone = tone,
                    inLiveArea = true,
                    action = if (offersOkay) { { TextButton(onClick = onAskOkay) { Text(stringResource(R.string.guest_im_okay)) } } } else null,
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
        val above = onScanCode != null || hasStatus || hasAlerts
        if (asksForWrist) {
            WristNumberField(
                value = wristValue,
                onValueChange = onWristValueChange,
                onSubmit = onWristNumberSubmitted,
                modifier = Modifier.fillMaxWidth().then(if (above) Modifier.padding(top = gap) else Modifier),
                identity = identity,
                liftsAboveKeyboard = !measuredOnly,
            )
        }
        if (beingFound) {
            Text(
                stringResource(R.string.guest_being_found),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().then(if (above || asksForWrist) Modifier.padding(top = gap) else Modifier),
            )
        }
    }
}

@Composable
private fun Boolean.thenText(text: Int): String? = if (this) stringResource(text) else null

/**
 * The firefly's part of the guest home (all of it held upright): [title] at the top, [below] at the
 * bottom of the firefly, and the firefly in the room between them (on tall screens at most [MAX_AIR]
 * more than it needs), a little below the top of that room so it sits nearer the screen's middle.
 * That room leaves out what shows below during a usual alert ([plainAlert]) and, where the firefly
 * still keeps [KEPT_FIREFLY] beside it, the warning that can come right with it ([usualAlert]); both
 * are measured, never shown. So through a usual alert the firefly's place and size depend only on
 * the screen, the text size and the title; with very large text the warning may move it. When
 * [below] is taller, the firefly gives way, first its air, then its size down to its smallest, so
 * the page does not scroll; only when even that is not enough (very large text with several
 * messages) the page scrolls rather than cut text off.
 */
@Composable
private fun FireflyPage(
    room: Dp,
    title: (@Composable () -> Unit)?,
    firefly: @Composable () -> Unit,
    below: @Composable () -> Unit,
    plainAlert: @Composable () -> Unit,
    usualAlert: @Composable () -> Unit,
    gap: Dp,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf({ if (title != null) title() }, firefly, below, plainAlert, usualAlert), modifier = modifier) { (titles, fireflies, belows, plain, usual), constraints ->
        val width = constraints.maxWidth
        val fill = Constraints.fixedWidth(width)
        val gap = gap.roundToPx()
        val room = room.roundToPx()
        val titlePlaced = titles.map { it.measure(fill) }
        val titleHeight = titlePlaced.sumOf { it.height }.let { if (it > 0) it + gap else 0 }
        val belowPlaced = belows.map { it.measure(fill) }
        val belowHeight = belowPlaced.sumOf { it.height }
        val fireflyLeast = fireflies.maxOfOrNull { it.minIntrinsicHeight(width) } ?: 0
        val fireflyKept = fireflyLeast + (KEPT_FIREFLY - MIN_FIREFLY).roundToPx()
        val reserve = maxOf(
            plain.sumOf { it.measure(fill).height },
            minOf(usual.sumOf { it.measure(fill).height }, room - titleHeight - fireflyKept - 2 * gap),
        )
        fun roomFor(belowHeight: Int) = if (belowHeight > 0) belowHeight + 2 * gap else 0
        val free = room - titleHeight - roomFor(maxOf(belowHeight, reserve))
        val usualFree = room - titleHeight - roomFor(reserve)
        val lift = minOf((reserve * LIFT_SHARE).toInt(), usualFree - fireflyKept, free - fireflyLeast).coerceAtLeast(0)
        val fireflyPlaced = fireflies.map { it.measure(fill.copy(maxHeight = maxOf(free - lift, fireflyLeast))) }
        val fireflyHeight = fireflyPlaced.maxOfOrNull { it.height } ?: 0
        val fireflyRoom = maxOf(fireflyHeight, minOf(free - lift, fireflyHeight + MAX_AIR.roundToPx()))
        val fireflyTop = titleHeight + lift
        val belowTop = fireflyTop + fireflyRoom + gap
        val height = if (belowHeight > 0 || reserve > 0) belowTop + belowHeight + gap else fireflyTop + fireflyRoom
        layout(width, maxOf(height, room)) {
            var y = 0
            for (placeable in titlePlaced) {
                placeable.placeRelative(0, y)
                y += placeable.height
            }
            fireflyPlaced.forEach { it.placeRelative(0, fireflyTop + (fireflyRoom - it.height) / 2) }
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

/** Between the parts of the page held sideways, where height is short. */
private val COMPACT_GAP = 8.dp

/** Held sideways, the firefly's share of the width; the page beside it takes the rest. */
private const val FIREFLY_SHARE = 0.33f

/** Held sideways, the space at the screen's left and right edges. */
private val SIDE_MARGIN = 16.dp

/** Held sideways, the space between the firefly's side and the page beside it. */
private val SIDE_SPACING = 24.dp

/** Held sideways, the firefly's side is never narrower than this. */
private val MIN_FIREFLY_SIDE = 200.dp

/** Most room around the firefly beyond its own height, so on tall screens what is below it stays in view. */
private val MAX_AIR = 300.dp

/** The firefly's least size where the page keeps room for the warning that can come with an alert. */
private val KEPT_FIREFLY = 160.dp

/** Of the room kept for an alert, the share the firefly sits lower, nearer the screen's middle, and smaller for it. */
private const val LIFT_SHARE = 0.25f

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
