package fairylight.sunken.dev.ui.team

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.animateContentSize
import fairylight.sunken.dev.ui.theme.card
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import fairylight.sunken.dev.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.ui.text.style.TextAlign
import fairylight.sunken.dev.ui.theme.AlarmButton
import fairylight.sunken.dev.ui.theme.AlarmContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp

/** Feed cards are outlined so they stand apart from the night background; urgent ones stand out by their colour alone. */
@Composable
internal fun feedCardBorder(urgent: Boolean) = if (urgent) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)

/** The buttons below a card's text: in one row while every label fits on one line, otherwise wrapped below each other. */
@Composable
internal fun CardButtons(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically, content = content)
}

/** A card's button; [main]: the one thing to do now, in the card's strongest colour. */
@Composable
internal fun CardButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, urgent: Boolean = false, main: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val colors = when {
        urgent && main -> ButtonDefaults.buttonColors(scheme.error, scheme.onError)
        urgent -> ButtonDefaults.buttonColors(AlarmButton, scheme.onErrorContainer)
        main -> ButtonDefaults.buttonColors(scheme.primaryContainer, scheme.onPrimaryContainer)
        else -> ButtonDefaults.buttonColors(scheme.surfaceContainerHighest, scheme.onSurface)
    }
    Button(onClick = onClick, colors = colors, contentPadding = PaddingValues(horizontal = 16.dp), modifier = modifier.heightIn(min = 44.dp)) {
        // As wide as its whole label at least, so a row that is too narrow wraps between buttons, not inside one.
        Text(label, textAlign = TextAlign.Center, modifier = Modifier.width(IntrinsicSize.Max))
    }
}

/**
 * Every item in the alert list has the same shape: the kind's icon, a title with the time at the
 * end of its first line, and at most two more lines (empty ones left out), so the time is always
 * in the same place. These texts wrap instead of being cut, whatever the font size. Open items add
 * their buttons below in [actions].
 */
@Composable
internal fun FeedCardLayout(
    icon: Painter,
    title: String,
    time: String,
    second: String?,
    third: String?,
    modifier: Modifier = Modifier,
    /** A line of its own below [third], of any length: cut to one line unless [noteOpen]; [onNoteCut] hears whether it is cut. */
    note: String? = null,
    noteOpen: Boolean = false,
    onNoteCut: (Boolean) -> Unit = {},
    urgent: Boolean = false,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
    /** Instead of [second] and [third]: one text in their place. */
    body: String? = null,
    /** False when [modifier] already makes the whole card one item for screen readers. */
    textsAsOneItem: Boolean = true,
    /** A card most likely not from this event: muted colours and a state TalkBack announces. */
    dimmed: Boolean = false,
    container: Color = if (dimmed) MaterialTheme.colorScheme.surface else if (urgent) AlarmContainer else MaterialTheme.colorScheme.surfaceContainer,
    content: Color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else if (urgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    /** Makes the whole card one tap target; its tap effect follows the card's rounded shape. */
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    /** Non-null shows an arrow that points down when closed and up when [expanded]. */
    expanded: Boolean? = null,
) {
    val shape = MaterialTheme.shapes.card
    val reducedMotion = LocalReducedMotion.current
    Card(
        modifier = modifier.fillMaxWidth().clip(shape).then(
            if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick) else Modifier,
        ).then(
            if (dimmed) {
                val state = stringResource(R.string.alert_state_probably_not_tonight)
                Modifier.semantics { stateDescription = state }
            } else {
                Modifier
            },
        ).then(
            if (expanded != null) {
                val state = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
                Modifier.semantics { stateDescription = state }
            } else {
                Modifier
            },
        ),
        shape = shape,
        border = if (dimmed) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIMMED_ALPHA)) else feedCardBorder(urgent),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Column(
            (if (reducedMotion) Modifier else Modifier.animateContentSize()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The texts are read as one item; the buttons stay separate actions.
            Row(if (textsAsOneItem) Modifier.semantics(mergeDescendants = true) { heading() } else Modifier, verticalAlignment = Alignment.Top) {
                KindBadge(icon, urgent, if (dimmed) Modifier.alpha(DIMMED_ALPHA) else Modifier)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    val lineStyle = MaterialTheme.typography.bodyMedium
                    // Each line is at least as tall as its style's line, whatever it contains (empty, emoji, ...).
                    val density = LocalDensity.current
                    val titleHeight = with(density) { titleStyle.lineHeight.toDp() }
                    val lineHeight = with(density) { lineStyle.lineHeight.toDp() }
                    Row(verticalAlignment = Alignment.Top) {
                        Text(title, style = titleStyle, modifier = Modifier.weight(1f).heightIn(min = titleHeight))
                        Text(
                            time,
                            style = MaterialTheme.typography.labelMedium.merge(TabularNumbers),
                            maxLines = 1,
                            modifier = Modifier.heightIn(min = titleHeight).wrapContentHeight(Alignment.CenterVertically).padding(start = 8.dp),
                        )
                        if (expanded != null) {
                            val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "arrow")
                            Icon(
                                Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier.padding(start = 4.dp).rotate(if (reducedMotion) (if (expanded) 180f else 0f) else turn),
                            )
                        }
                    }
                    // No empty lines: the card ends where its text ends.
                    if (body != null) {
                        Text(body, style = lineStyle)
                    } else {
                        listOfNotNull(second?.ifBlank { null }, third?.ifBlank { null }).forEach {
                            Text(it, style = lineStyle, modifier = Modifier.heightIn(min = lineHeight))
                        }
                        if (note != null) {
                            Text(
                                note,
                                style = lineStyle,
                                maxLines = if (noteOpen) Int.MAX_VALUE else 1,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { onNoteCut(it.isLineEllipsized(it.lineCount - 1)) },
                                modifier = Modifier.heightIn(min = lineHeight),
                            )
                        }
                    }
                }
            }
            actions?.invoke(this)
        }
    }
}

/** How faint the badge and border of a dimmed card are; its text stays fully readable. */
private const val DIMMED_ALPHA = 0.6f

/** How a card looks while its resolved or found waits for the undo window: dimmed. */
internal const val PENDING_ALPHA = 0.6f

/** In place of a card's buttons while its resolved or found waits for the undo window. */
@Composable
internal fun PendingText(text: String) {
    androidx.compose.material3.Text(text, style = MaterialTheme.typography.labelLarge)
}
