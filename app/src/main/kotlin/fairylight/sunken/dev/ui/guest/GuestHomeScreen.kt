package fairylight.sunken.dev.ui.guest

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
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.R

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
    banner: @Composable () -> Unit = {},
    /** The practice guide, at the top under the title; give it a steady height (TallestOf) so nothing moves. */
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
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            Column {
                CenterAlignedTopAppBar(
                colors = transparentBarColors(),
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
                if (guide != null) Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { guide() }
            }
        },
    ) { padding ->
        var bannerHeight by remember { mutableIntStateOf(0) }
        var statusHeight by remember { mutableIntStateOf(0) }
        val reducedMotion = LocalReducedMotion.current
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        // The firefly keeps one place: centred in the space above a status area that is reserved
        // from the start. Status cards fade in and out inside that area, so nothing ever slides.
        val density = LocalDensity.current
        // Only when more status shows than the reserved room does the firefly's space shrink, smoothly.
        val status = maxOf(STATUS_SPACE, with(density) { statusHeight.toDp() })
        val target = (maxHeight - with(density) { bannerHeight.toDp() } - status - 48.dp).coerceAtLeast(0.dp)
        val free by animateDpAsState(target, if (reducedMotion) snap() else tween(300), label = "firefly space")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().onSizeChanged { bannerHeight = it.height }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (eventName != null) {
                        Column(Modifier.semantics(mergeDescendants = true) { heading() }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.guest_welcome_to), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(eventName, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        }
                    }
                    banner()
                    PublicAlertCarousel(publicAlerts)
                }
            }
            Box(Modifier.fillMaxWidth().heightIn(min = free), contentAlignment = Alignment.Center) {
                BulbButton(onTriggered = onBulbTriggered, enabled = canCall, caption = {
                    Text(
                        stringResource(R.string.bulb_label),
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                    )
                })
            }
            Column(
                Modifier.fillMaxWidth().heightIn(min = STATUS_SPACE).onSizeChanged { statusHeight = it.height },
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (onScanCode != null) ScanCodeCard(onScanCode)
                stateText(alert.phase)?.let { (text, tone) ->
                    GuestStatusCard(
                        text = stringResource(text),
                        tone = tone,
                        liveRegion = if (alert.phase == GuestPhase.COMING) LiveRegionMode.Assertive else LiveRegionMode.Polite,
                        announcementPrefix = prefix,
                        action = onImOkay?.let { { TextButton(onClick = { confirmOkay = true }) { Text(stringResource(R.string.guest_im_okay)) } } },
                    )
                }
                if (alert.phase == GuestPhase.IDLE && alert.cancelledAtMillis != null) {
                    var showOkay by remember(alert.cancelledAtMillis) { mutableStateOf(true) }
                    LaunchedEffect(alert.cancelledAtMillis) {
                        delay(OKAY_SHOWN_MILLIS)
                        showOkay = false
                    }
                    if (showOkay) GuestStatusCard(stringResource(R.string.guest_okay_sent), StatusTone.GOOD, announcementPrefix = prefix)
                }
                if (open && !alert.hasEventCode) GuestStatusCard(stringResource(R.string.guest_no_code), StatusTone.INFO, announcementPrefix = prefix)
                if (alert.showFallback) GuestStatusCard(stringResource(R.string.guest_fallback), StatusTone.WARNING, announcementPrefix = prefix)
                if (alert.noPeersNearby) GuestStatusCard(stringResource(R.string.guest_no_peers), StatusTone.WARNING, announcementPrefix = prefix)
                if (alert.phase != GuestPhase.IDLE) {
                    if (ui.wristNumberSent) {
                        GuestStatusCard(stringResource(sentText(ui.identity)), StatusTone.INFO)
                    } else if (!ui.canAddWristNumber) {
                        GuestStatusCard(stringResource(R.string.wrist_needs_code), StatusTone.INFO)
                    } else {
                        WristNumberField(onSubmit = onWristNumberSubmitted, modifier = Modifier.fillMaxWidth(), identity = ui.identity, initial = myName)
                    }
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
            dismissButton = { TextButton(onClick = { confirmOkay = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
}

/** How long "The team knows you're okay." stays after taking back a call. */
private const val OKAY_SHOWN_MILLIS = 10_000L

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
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.guest_scan_hint), style = MaterialTheme.typography.bodyLarge)
            FilledTonalButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.guest_scan_action)) }
        }
    }
}
