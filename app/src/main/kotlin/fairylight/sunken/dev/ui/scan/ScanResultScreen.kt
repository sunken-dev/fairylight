package fairylight.sunken.dev.ui.scan

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import fairylight.sunken.dev.ui.common.IconBadge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import fairylight.sunken.dev.ui.common.focusRing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import fairylight.sunken.dev.ui.guest.SavedWristNumberInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.RefusalReason
import fairylight.sunken.dev.event.ScanOutcome
import fairylight.sunken.dev.event.event
import fairylight.sunken.dev.ui.common.WarningBanner

@Composable
fun ScanResultContent(
    outcome: ScanOutcome,
    onDone: () -> Unit,
    onRetry: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    modifier: Modifier = Modifier,
    onLeaveAndRetry: () -> Unit = {},
    onCancel: () -> Unit = {},
    /** The event this phone is in; the refusal "in another event" offers to leave it. */
    activeEvent: OfferedCode? = null,
    /** The wristband number a guest gives right after joining, cleaned; saved for every call tonight. */
    onWristNumber: (String) -> Unit = {},
) {
    when (outcome) {
        is ScanOutcome.Joined -> ResultLayout(
            modifier,
            icon = { ResultIcon(Icons.Filled.CheckCircle, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.tertiary) },
        ) {
                val name = outcome.mode.event?.name.orEmpty()
                Heading(
                    stringResource(
                        if (outcome.mode is EventMode.Team) R.string.scan_joined_team else R.string.scan_joined_guest,
                        name,
                    ),
                )
                Text(
                    stringResource(if (outcome.mode is EventMode.Team) R.string.scan_joined_team_text else R.string.scan_joined_guest_text),
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (outcome.clockWarning) WarningBanner(stringResource(R.string.scan_clock_warning))
                if (outcome.conflict) WarningBanner(stringResource(R.string.scan_conflict))
                // Asked now, so a guest in trouble only has to hold the firefly.
                val identity = (outcome.mode as? EventMode.Guest)?.entrance?.event?.identity?.takeIf { it.allowsNumber }
                var number by rememberSaveable { mutableStateOf("") }
                if (identity != null) SavedWristNumberInput(identity, number, onValueChange = { number = it })
                Button(
                    onClick = {
                        identity?.limit(number)?.takeIf { it.isNotEmpty() }?.let(onWristNumber)
                        onDone()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.scan_done)) }
            }
        is ScanOutcome.Refused -> ResultLayout(
            modifier,
            icon = { ResultIcon(Icons.Filled.Warning, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error) },
        ) {
                Heading(stringResource(refusalText(outcome.reason)))
                if (outcome.reason == RefusalReason.NO_SCREEN_LOCK) {
                    Button(onClick = onOpenSecuritySettings, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.scan_set_screen_lock))
                    }
                    OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_try_again)) }
                } else if (outcome.reason == RefusalReason.OTHER_EVENT_ACTIVE) {
                    var confirmLeave by rememberSaveable { mutableStateOf(false) }
                    Button(onClick = { confirmLeave = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.scan_leave_and_retry))
                    }
                    OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bulb_confirm_cancel)) }
                    if (confirmLeave) {
                        AlertDialog(
                            onDismissRequest = { confirmLeave = false },
                            title = { Text(stringResource(R.string.scan_leave_title, activeEvent?.eventName.orEmpty())) },
                            text = {
                                Text(stringResource(if (activeEvent?.team == true) R.string.settings_leave_text_team else R.string.settings_leave_text_guest))
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    confirmLeave = false
                                    onLeaveAndRetry()
                                }) { Text(stringResource(R.string.settings_leave_confirm)) }
                            },
                            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
                        )
                    }
                } else {
                    Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_try_again)) }
                }
            }
    }
}

/**
 * The result's icon above its texts and buttons; held sideways the icon sits beside them, so the
 * buttons stay on screen without scrolling. The texts scroll only when they are larger than the screen.
 */
@Composable
private fun ResultLayout(modifier: Modifier, icon: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { icon() }
                fairylight.sunken.dev.ui.common.CenteredColumn(Modifier.weight(2f), spacing = 12.dp, content = content)
            }
        } else {
            fairylight.sunken.dev.ui.common.CenteredColumn {
                icon()
                content()
            }
        }
    }
}

/** The result's icon in a circle, as large as the setup guide's step icons. */
@Composable
private fun ResultIcon(icon: ImageVector, container: Color, content: Color) {
    IconBadge(icon, container, content, Modifier.testTag(RESULT_ICON_TAG), size = 72.dp)
}

internal const val RESULT_ICON_TAG = "scanResultIcon"

/**
 * Asks before a code from outside the app (link, NFC, shared text or picture) is joined: which
 * event, and whether this phone joins as a guest or as a team phone.
 */
@Composable
fun JoinConfirmContent(offered: OfferedCode, onJoin: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    fairylight.sunken.dev.ui.common.CenteredColumn(modifier) {
        Heading(stringResource(R.string.import_confirm_title))
        Text(offered.eventName, style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(if (offered.team) R.string.import_confirm_team else R.string.import_confirm_guest),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onJoin, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_join)) }
        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bulb_confirm_cancel)) }
    }
}

/** Takes focus when it appears, so TalkBack reads the result even though the camera view just vanished. */
@Composable
private fun Heading(text: String) {
    val focus = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(text) { focus.requestFocus() }
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier
            .focusRing(interaction, MaterialTheme.shapes.small)
            .padding(4.dp)
            .focusRequester(focus)
            .focusable(interactionSource = interaction)
            .semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
    )
}

@StringRes
fun refusalText(reason: RefusalReason): Int = when (reason) {
    RefusalReason.INVALID_CODE -> R.string.scan_invalid
    RefusalReason.UNSUPPORTED_VERSION -> R.string.scan_unsupported
    RefusalReason.OLDER_TEAM_CODE -> R.string.scan_older
    RefusalReason.KEYS_CHANGED -> R.string.scan_keys_changed
    RefusalReason.OTHER_EVENT_ACTIVE -> R.string.scan_other_event
    RefusalReason.NO_SCREEN_LOCK -> R.string.scan_no_screen_lock
    RefusalReason.EXPIRED -> R.string.scan_expired
    RefusalReason.NOT_SAVED -> R.string.scan_not_saved
    RefusalReason.IS_BEACON -> R.string.scan_is_beacon
}
