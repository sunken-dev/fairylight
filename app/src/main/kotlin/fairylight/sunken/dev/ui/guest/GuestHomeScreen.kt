package fairylight.sunken.dev.ui.guest

import fairylight.sunken.dev.ui.common.AccountButton
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import fairylight.sunken.dev.guest.GuestStatus
import fairylight.sunken.dev.guest.GuestWarning
import fairylight.sunken.dev.guest.stopsCalls
import fairylight.sunken.dev.ui.setup.setupBannerText
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment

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
    /** The guest has read that the team resolved the alert: the page is ready for a new one. */
    onResolvedRead: () -> Unit = {},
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
    val canAlertAgain = (open && alert.showFallback) || alert.phase == GuestPhase.RESOLVED
    val guestStatus = GuestStatus.of(setupStep, alert)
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
                            AccountButton(myName, onOpenSettings)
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
                if (sideways) {
                    HoldCaption(guestStatus, canAlertAgain)
                } else {
                    HoldOrStatus(guestStatus, canAlertAgain, helpPoint, prefix)
                }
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
                statusBeside = sideways,
                onScanCode = onScanCode,
                onFixSetup = onFixSetup,
                onAskOkay = { confirmOkay = true },
                onResolvedRead = onResolvedRead,
                onWristNumberSubmitted = onWristNumberSubmitted,
            )
        }
        @Composable
        fun shownStatus(measuredOnly: Boolean = false) =
            status(shown = alert, step = setupStep, teamMessages = if (sideways) publicAlerts else emptyList(), found = beingFound, wristSent = ui.wristNumberSent, offersOkay = onImOkay != null && alert.canCancel, measuredOnly = measuredOnly)
        val below = @Composable { shownStatus() }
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
                    messages = {},
                    firefly = firefly,
                    below = {},
                    belowProbe = {},
                    plainAlert = {},
                    usualAlert = {},
                    gap = COMPACT_GAP,
                    modifier = Modifier.width(fireflySide).fillMaxHeight().verticalScroll(rememberScrollState()),
                )
                // Scrolls only as a last resort, when the page is taller than the screen even so.
                // What is below the guide reaches down to the bottom, so its warning sits there as held upright.
                Layout(
                    contents = listOf({ if (guideBeside) guide?.invoke() }, below),
                    modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(vertical = COMPACT_GAP),
                ) { (guides, belows), constraints ->
                    val loose = Constraints(maxWidth = constraints.maxWidth)
                    val guidePlaced = guides.map { it.measure(loose) }
                    val guideHeight = guidePlaced.sumOf { it.height }.let { if (it > 0) it + gap.roundToPx() else 0 }
                    val room = (pageHeight - COMPACT_GAP * 2).roundToPx()
                    val belowPlaced = belows.map { it.measure(loose.copy(minHeight = (room - guideHeight).coerceAtLeast(0))) }
                    layout(constraints.maxWidth, guideHeight + belowPlaced.sumOf { it.height }) {
                        guidePlaced.forEach { it.placeRelative(0, 0) }
                        belowPlaced.forEach { it.placeRelative(0, guideHeight) }
                    }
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
                messages = { PublicAlerts(publicAlerts) },
                firefly = firefly,
                below = below,
                belowProbe = { Box(Modifier.clearAndSetSemantics {}) { shownStatus(measuredOnly = true) } },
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
 * sideways, with the team's messages first, which held upright stand above the firefly). Its messages,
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
    /** Held sideways the status is part of this area instead of under the firefly. */
    statusBeside: Boolean,
    onScanCode: (() -> Unit)?,
    onFixSetup: () -> Unit,
    onAskOkay: () -> Unit,
    onResolvedRead: () -> Unit,
    onWristNumberSubmitted: (String) -> Unit,
) {
    val open = alert.phase == GuestPhase.SENT || alert.phase == GuestPhase.RECEIVED
    val status = GuestStatus.of(setupStep, alert)
    val takenBack = (alert.phase == GuestPhase.IDLE && alert.cancelledAtMillis != null).thenText(R.string.guest_okay_sent)
    val noCode = (open && !alert.hasEventCode).thenText(R.string.guest_no_code)
    val sendsItself = (alert.phase == GuestPhase.SENT && alert.noPeersNearby && !setupStep.stopsCalls).thenText(R.string.guest_sends_itself)
    val warning = GuestWarning.of(setupStep, alert)
    val warningText = warning?.let { warningText(it, alert.phase, helpPoint) }
    val wristInfo = when {
        alert.phase == GuestPhase.IDLE || alert.phase == GuestPhase.RESOLVED -> null
        wristNumberSent -> stringResource(sentText(identity))
        !canAddWristNumber -> stringResource(R.string.wrist_needs_code)
        else -> null
    }
    val hasStatus = listOfNotNull(sendsItself, takenBack, noCode, warningText, wristInfo).isNotEmpty()
    val asksForWrist = alert.phase != GuestPhase.IDLE && alert.phase != GuestPhase.RESOLVED && wristInfo == null
    val hasAlerts = publicAlerts.isNotEmpty()
    // What the guest can do about the alert, between the messages and the warning.
    @Composable
    fun wristField(copy: Boolean, modifier: Modifier) {
        if (asksForWrist) {
            WristNumberField(
                value = wristValue,
                onValueChange = onWristValueChange,
                onSubmit = onWristNumberSubmitted,
                modifier = modifier,
                identity = identity,
                liftsAboveKeyboard = !copy,
            )
        }
    }

    @Composable
    fun alertActions(copy: Boolean) = AlertActions(
        gap = gap,
        okay = when {
            alert.phase == GuestPhase.RESOLVED -> { { PageButton(R.string.guest_resolved_ok, onResolvedRead, it) } }
            offersOkay && alert.phase != GuestPhase.IDLE -> { { PageButton(R.string.guest_im_okay, onAskOkay, it) } }
            else -> null
        },
        wristField = if (asksForWrist) { { wristField(copy, it) } } else null,
    )

    // Above the messages: it comes late in an alert, and there it moves nothing below it.
    @Composable
    fun beingFoundLine() {
        if (beingFound) {
            Text(
                stringResource(R.string.guest_being_found),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    // The status, the wristband field and the warning sit together at the bottom. The field and the
    // being-found line are laid over the room the live region leaves for them, so they stay outside it.
    val places = remember { StatusPlaces() }
    Layout(
        contents = listOf(
            {
                Column {
                    PublicAlerts(publicAlerts)
                    if (statusBeside) StatusBeside(status, helpPoint, prefix, if (hasAlerts && status != null) Modifier.padding(top = gap) else Modifier)
                    if (onScanCode != null) Box(if (hasAlerts || (statusBeside && status != null)) Modifier.padding(top = gap) else Modifier) { ScanCodeCard(onScanCode) }
                }
            },
            { beingFoundLine() },
            { alertActions(measuredOnly) },
            {
                MessagesAndWarning(
                    gap = gap,
                    places = places,
                    aboveRoom = { beingFoundLine() },
                    middleRoom = { alertActions(true) },
                    modifier = Modifier.fillMaxWidth().liveArea(prefix = prefix.takeIf { hasStatus }),
                    messages = {
                        sendsItself?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        takenBack?.let { GuestStatusCard(it, StatusTone.GOOD, inLiveArea = true) }
                        noCode?.let { GuestStatusCard(it, StatusTone.INFO, inLiveArea = true) }
                        wristInfo?.let { GuestStatusCard(it, StatusTone.INFO, inLiveArea = true) }
                    },
                    warning = {
                        if (warning != null && warningText != null) {
                            if (warning.fixable) {
                                WarningBanner(warningText, actionLabel = stringResource(R.string.banner_fix), onAction = onFixSetup, inLiveArea = true, urgent = warning.urgent)
                            } else {
                                WarningBanner(warningText, inLiveArea = true, urgent = warning.urgent)
                            }
                        }
                    },
                )
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) { (heads, beingFoundLines, wristFields, lives), constraints ->
        val gapPx = gap.roundToPx()
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val headPlaced = heads.map { it.measure(loose) }
        val headHeight = headPlaced.sumOf { it.height }
        val beingFoundPlaced = beingFoundLines.map { it.measure(loose) }
        val wristPlaced = wristFields.map { it.measure(loose) }
        val liveTopIfShown = if (headHeight > 0) headHeight + gapPx else 0
        val live = lives.single().measure(loose.copy(minHeight = (constraints.minHeight - liveTopIfShown).coerceAtLeast(0)))
        val liveTop = if (live.height > 0) liveTopIfShown else headHeight
        layout(constraints.maxWidth, maxOf(liveTop + live.height, constraints.minHeight)) {
            headPlaced.forEach { it.placeRelative(0, 0) }
            live.placeRelative(0, liveTop)
            beingFoundPlaced.forEach { it.placeRelative(0, liveTop + places.aboveTop) }
            wristPlaced.forEach { it.placeRelative(0, liveTop + places.middleTop) }
        }
    }
}

/**
 * Where [MessagesAndWarning] last left room for what is laid over it, from its top. State, so the
 * status area places those again whenever it moves them, also when only it was measured again
 * (a status card that grows).
 */
private class StatusPlaces {
    var aboveTop by mutableIntStateOf(0)
    var middleTop by mutableIntStateOf(0)
}

/**
 * The status area's one live region, at the bottom of the height it is given: its [messages], then
 * the [warning] last. It keeps room above the messages for [aboveRoom] and between them and the
 * warning for [middleRoom], measure-only copies of the being-found line and the wristband field: the
 * real ones are laid over that room, outside the live region, where [places] says.
 */
@Composable
private fun MessagesAndWarning(
    gap: Dp,
    places: StatusPlaces,
    modifier: Modifier,
    aboveRoom: @Composable () -> Unit,
    messages: @Composable () -> Unit,
    middleRoom: @Composable () -> Unit,
    warning: @Composable () -> Unit,
) {
    Layout(
        contents = listOf(
            { Box(Modifier.clearAndSetSemantics {}) { aboveRoom() } },
            { Column(verticalArrangement = Arrangement.spacedBy(gap)) { messages() } },
            { Box(Modifier.clearAndSetSemantics {}) { middleRoom() } },
            warning,
        ),
        modifier = modifier,
    ) { (aboveRooms, messageColumns, middleRooms, warnings), constraints ->
        val gapPx = gap.roundToPx()
        val loose = Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth)
        val aboveHeight = aboveRooms.single().measure(loose).height
        val messagesPlaced = messageColumns.single().measure(loose)
        val middleHeight = middleRooms.single().measure(loose).height
        val warningPlaced = warnings.map { it.measure(loose) }
        val heights = listOf(aboveHeight, messagesPlaced.height, middleHeight, warningPlaced.sumOf { it.height })
        val shown = heights.filter { it > 0 }
        val content = shown.sum() + gapPx * maxOf(0, shown.size - 1)
        var y = maxOf(0, constraints.minHeight - content)
        val tops = heights.map { height -> y.also { if (height > 0) y += height + gapPx } }
        places.aboveTop = tops[0]
        places.middleTop = tops[2]
        layout(constraints.maxWidth, maxOf(content, constraints.minHeight)) {
            messagesPlaced.placeRelative(0, tops[1])
            warningPlaced.forEach { it.placeRelative(0, tops[3]) }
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
 * messages) the page scrolls rather than cut text off. The team's [messages] stand under the title
 * in the air above the firefly; where that is too low for them, the firefly gives way from its top,
 * so what is below it stays in place.
 */
@Composable
private fun FireflyPage(
    room: Dp,
    title: (@Composable () -> Unit)?,
    messages: @Composable () -> Unit,
    firefly: @Composable () -> Unit,
    below: @Composable () -> Unit,
    /** [below] again, measured only, for its height without the room it is stretched to. */
    belowProbe: @Composable () -> Unit,
    plainAlert: @Composable () -> Unit,
    usualAlert: @Composable () -> Unit,
    gap: Dp,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf({ if (title != null) title() }, firefly, below, belowProbe, plainAlert, usualAlert, messages), modifier = modifier) { parts, constraints ->
        val (titles, fireflies, belows, probes, plain) = parts
        val usual = parts[5]
        val messages = parts[6]
        val width = constraints.maxWidth
        val fill = Constraints.fixedWidth(width)
        val gap = gap.roundToPx()
        val room = room.roundToPx()
        val titlePlaced = titles.map { it.measure(fill) }
        val titleHeight = titlePlaced.sumOf { it.height }.let { if (it > 0) it + gap else 0 }
        val fireflyLeast = fireflies.maxOfOrNull { it.minIntrinsicHeight(width) } ?: 0
        val fireflyKept = fireflyLeast + (KEPT_FIREFLY - MIN_FIREFLY).roundToPx()
        val reserve = maxOf(
            plain.sumOf { it.measure(fill).height },
            minOf(usual.sumOf { it.measure(fill).height }, room - titleHeight - fireflyKept - 2 * gap),
        )
        fun roomFor(belowHeight: Int) = if (belowHeight > 0) belowHeight + 2 * gap else 0
        val usualFree = room - titleHeight - roomFor(reserve)
        // What is below as tall as its content, from a copy measured only: the firefly gives way to it.
        val belowHeight = probes.sumOf { it.measure(fill).height }
        val free = room - titleHeight - roomFor(maxOf(belowHeight, reserve))
        val lift = minOf((reserve * LIFT_SHARE).toInt(), usualFree - fireflyKept, free - fireflyLeast).coerceAtLeast(0)
        val messagesPlaced = messages.map { it.measure(fill) }
        // Without a gap: the firefly's own room begins with air.
        val messagesHeight = messagesPlaced.sumOf { it.height }
        val fireflyPlaced = fireflies.map { it.measure(fill.copy(maxHeight = maxOf(free - maxOf(lift, messagesHeight), fireflyLeast))) }
        val fireflyHeight = fireflyPlaced.maxOfOrNull { it.height } ?: 0
        val fireflyRoom = maxOf(fireflyHeight, minOf(free - lift, fireflyHeight + MAX_AIR.roundToPx()))
        val fireflyTop = titleHeight + maxOf(lift + (fireflyRoom - fireflyHeight) / 2, messagesHeight)
        val belowTop = maxOf(titleHeight + lift + fireflyRoom, fireflyTop + fireflyHeight) + gap
        // The one shown fills the room down to the screen's bottom, so its warning sits there.
        val belowPlaced = belows.map { it.measure(fill.copy(minHeight = (room - belowTop - gap).coerceAtLeast(0), maxHeight = Constraints.Infinity)) }
        val belowShown = belowPlaced.sumOf { it.height }
        val height = if (belowHeight > 0 || reserve > 0) belowTop + belowShown + gap else belowTop - gap
        layout(width, maxOf(height, room)) {
            var y = 0
            for (placeable in titlePlaced) {
                placeable.placeRelative(0, y)
                y += placeable.height
            }
            y = titleHeight
            for (placeable in messagesPlaced) {
                placeable.placeRelative(0, y)
                y += placeable.height
            }
            fireflyPlaced.forEach { it.placeRelative(0, fireflyTop) }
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

/** From this width the actions of an alert sit side by side. */
private val ACTIONS_BESIDE_FROM = 480.dp

/** Side by side, the button's share of the width; the field needs more for its label. */
private const val OKAY_SHARE = 0.4f

/** The firefly's least size where the page keeps room for the warning that can come with an alert. */
private val KEPT_FIREFLY = 160.dp

/** Of the room kept for an alert, the share the firefly sits lower, nearer the screen's middle, and smaller for it. */
private const val LIFT_SHARE = 0.25f

private fun sentText(identity: GuestIdentity): Int = when (identity) {
    GuestIdentity.NAME -> R.string.name_sent
    GuestIdentity.WRIST_NUMBER -> R.string.wrist_sent
    GuestIdentity.NAME_OR_NUMBER -> R.string.name_or_number_sent
}

@Composable
private fun warningText(warning: GuestWarning, phase: GuestPhase, helpPoint: String?): String = listOfNotNull(
    when {
        !warning.unreachable -> null
        phase == GuestPhase.IDLE -> stringResource(R.string.guest_no_peers, goForHelp(helpPoint))
        else -> stringResource(R.string.guest_unreachable)
    },
    warning.setup?.let(::setupBannerText)?.let { stringResource(it) },
).joinToString(" ")

/** The page's actions during an alert, each over the full width; side by side where the page is wide and low. */
@Composable
private fun AlertActions(gap: Dp, okay: (@Composable (Modifier) -> Unit)?, wristField: (@Composable (Modifier) -> Unit)?) {
    BoxWithConstraints {
        if (maxWidth >= ACTIONS_BESIDE_FROM) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                okay?.invoke(Modifier.weight(OKAY_SHARE))
                wristField?.invoke(Modifier.weight(1f - OKAY_SHARE))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                okay?.invoke(Modifier.fillMaxWidth())
                wristField?.invoke(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PageButton(label: Int, onClick: () -> Unit, modifier: Modifier) {
    FilledTonalButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp)) { Text(stringResource(label)) }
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
