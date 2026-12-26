package fairylight.sunken.dev.ui.guest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.liveArea
import fairylight.sunken.dev.guest.CallTile
import fairylight.sunken.dev.setup.SetupStep
import kotlinx.coroutines.delay

/** A hold has to start this soon after the screen opens (or after letting go early); otherwise it closes. */
const val HOLD_START_MILLIS = 3_000L

/**
 * The call screen the lock-screen tile opens: only the firefly (hold 2 s to call), how an open
 * call is going and a setup problem that stops calls ([setupStep], CallTile.lockScreenStatus);
 * nothing about the event. Without a call it closes when no hold starts within [holdStartMillis],
 * unless [keepOpen] (users of assistive services need more time) or a setup problem shows.
 */
@Composable
fun LockScreenCallScreen(
    call: GuestAlertState,
    canCall: Boolean,
    radioRunning: Boolean,
    keepOpen: Boolean,
    onCall: () -> Unit,
    onClose: () -> Unit,
    holdStartMillis: Long = HOLD_START_MILLIS,
    setupStep: SetupStep = SetupStep.READY,
) {
    val currentOnClose by rememberUpdatedState(onClose)
    var holding by remember { mutableStateOf(false) }
    val status = CallTile.lockScreenStatus(call, radioRunning, setupStep)
    val setupProblem = status.lastOrNull() in SETUP_TEXTS
    val waitsForHold = call.phase == GuestPhase.IDLE && !keepOpen && !setupProblem
    LaunchedEffect(holding, waitsForHold) {
        if (!holding && waitsForHold) {
            delay(holdStartMillis)
            // A touch can land just before the time is up, before this effect restarts.
            if (!holding) currentOnClose()
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            val caption = @Composable {
                Text(
                    stringResource(R.string.bulb_label),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { testTag = LOCK_CAPTION_TAG },
                )
            }
            // The status takes the caption's place once an alert is open; the room for both is always
            // kept, so the firefly never moves.
            val canAlertAgain = canCall && ((call.showFallback && call.phase != GuestPhase.COMING) || call.phase == GuestPhase.RESOLVED)
            val message = @Composable {
                // Always there, also before a call, so its first status is announced too.
                val (tone, announce) = when {
                    setupProblem -> StatusTone.WARNING to LiveRegionMode.Assertive
                    status.isEmpty() -> StatusTone.PROGRESS to LiveRegionMode.Polite
                    else -> statusStyle(status.single())
                }
                val lines = status.map { stringResource(it) }
                val said = if (lines.size == 2) stringResource(R.string.lock_status_and_fix, lines[0], lines[1]) else lines.singleOrNull().orEmpty()
                RoomForAll(
                    modifier = Modifier.liveArea(announce),
                    shown = {
                        Column(verticalArrangement = Arrangement.spacedBy(MESSAGE_GAP)) {
                            if (call.phase == GuestPhase.IDLE) caption()
                            if (said.isNotEmpty()) GuestStatusCard(said, tone, inLiveArea = true)
                            if (canAlertAgain) AlertAgain()
                        }
                    },
                    others = {
                        Column {
                            caption()
                            Spacer(Modifier.height(MESSAGE_GAP + STATUS_MIN_HEIGHT))
                        }
                    },
                )
            }
            val firefly = @Composable { withMessage: Boolean ->
                // The activity vibrates once the call is really out (SentHaptics).
                BulbButton(
                    onTriggered = onCall,
                    enabled = canCall,
                    onHoldingChange = { holding = it },
                    vibrateOnCall = false,
                    caption = message.takeIf { withMessage },
                )
            }
            BoxWithConstraints(Modifier.fillMaxSize().padding(24.dp)) {
                if (maxWidth > maxHeight) {
                    // Held sideways: the firefly as large as the height allows on one side; what to do and
                    // how the alert goes on the other, so both halves are in use also before an alert.
                    Row(
                        Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { firefly(false) }
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            message()
                        }
                    }
                } else {
                    // Centred while it fits; with large text on a small screen it scrolls.
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        firefly(true)
                    }
                }
            }
            // Last, so it lies above the scrolling content and always takes its tap.
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.lock_close))
            }
        }
    }
}

internal const val LOCK_CAPTION_TAG = "lockScreenCaption"

/** The height of one status card, kept while there is none so the firefly stays in place. */
private val STATUS_MIN_HEIGHT = 56.dp

/** Between what to do and how the alert is going. */
private val MESSAGE_GAP = 16.dp

/** What CallTile.lockScreenStatus says about a setup problem; it comes last. */
private val SETUP_TEXTS = setOf(R.string.lock_permissions, R.string.lock_location, R.string.lock_bluetooth)

/** Like on the home screen: a problem or someone coming is announced at once, progress politely. */
private fun statusStyle(text: Int): Pair<StatusTone, LiveRegionMode> = when (text) {
    R.string.tile_open_app, R.string.tile_no_connection, R.string.tile_no_answer, R.string.tile_no_connection_no_answer -> StatusTone.WARNING to LiveRegionMode.Assertive
    R.string.tile_coming -> StatusTone.GOOD to LiveRegionMode.Assertive
    R.string.tile_resolved -> StatusTone.INFO to LiveRegionMode.Polite
    else -> StatusTone.PROGRESS to LiveRegionMode.Polite
}
