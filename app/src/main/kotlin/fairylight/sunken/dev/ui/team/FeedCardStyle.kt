package fairylight.sunken.dev.ui.team

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import fairylight.sunken.dev.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Every feed card is outlined so it stands apart from the night background; urgent ones in the alarm colour. */
@Composable
internal fun feedCardBorder(urgent: Boolean) = BorderStroke(
    1.dp,
    if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
)

/** The main button on an urgent (red) card: in the card's own alarm colours rather than the app's lavender. */
@Composable
internal fun urgentButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.error,
    contentColor = MaterialTheme.colorScheme.onError,
)

/** Secondary buttons on an urgent card: outlined in the card's text colour. */
@Composable
internal fun urgentOutlinedColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(
    contentColor = MaterialTheme.colorScheme.onErrorContainer,
)

@Composable
internal fun urgentOutlinedBorder() = BorderStroke(1.dp, MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.6f))

/**
 * Every item in the alert list has the same shape: the kind's icon, a title with the time at its
 * end, and at most two more lines (long texts are cut, empty ones left out), so the time is
 * always in the same place. Open items add their buttons below in [actions].
 */
@Composable
internal fun FeedCardLayout(
    icon: Painter,
    title: String,
    time: String,
    second: String?,
    third: String?,
    modifier: Modifier = Modifier,
    urgent: Boolean = false,
    /** Instead of [second] and [third]: one text over the same two lines, cut after them. */
    body: String? = null,
    /** False when [modifier] already makes the whole card one item for screen readers. */
    textsAsOneItem: Boolean = true,
    container: Color = if (urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
    content: Color = if (urgent) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    /** Makes the whole card one tap target; its tap effect follows the card's rounded shape. */
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    /** Non-null shows an arrow that points down when closed and up when [expanded]. */
    expanded: Boolean? = null,
) {
    val shape = MaterialTheme.shapes.extraLarge
    val reducedMotion = LocalReducedMotion.current
    Card(
        modifier = modifier.fillMaxWidth().clip(shape).then(
            if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, onClick = onClick) else Modifier,
        ).then(
            if (expanded != null) {
                val state = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
                Modifier.semantics { stateDescription = state }
            } else {
                Modifier
            },
        ),
        shape = shape,
        border = feedCardBorder(urgent),
        colors = CardDefaults.cardColors(containerColor = container, contentColor = content),
    ) {
        Column(
            (if (reducedMotion) Modifier else Modifier.animateContentSize()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The texts are read as one item; the buttons stay separate actions.
            Row(if (textsAsOneItem) Modifier.semantics(mergeDescendants = true) { heading() } else Modifier, verticalAlignment = Alignment.Top) {
                KindBadge(icon, urgent)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    val titleStyle = MaterialTheme.typography.titleMedium
                    val lineStyle = MaterialTheme.typography.bodyMedium
                    // Each line has the height of its style's line, whatever it contains (empty, emoji, ...),
                    // so every card is equally tall.
                    val density = LocalDensity.current
                    val titleHeight = with(density) { titleStyle.lineHeight.toDp() }
                    val lineHeight = with(density) { lineStyle.lineHeight.toDp() }
                    Row(Modifier.height(titleHeight), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(time, style = MaterialTheme.typography.labelMedium.merge(TabularNumbers), maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                        if (expanded != null) {
                            val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "arrow")
                            Icon(
                                Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier.padding(start = 4.dp).rotate(if (reducedMotion) (if (expanded) 180f else 0f) else turn),
                            )
                        }
                    }
                    // At most two more lines, and no empty ones: the card ends where its text ends.
                    if (body != null) {
                        Text(body, style = lineStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    } else {
                        listOfNotNull(second?.ifBlank { null }, third?.ifBlank { null }).forEach {
                            Text(it, style = lineStyle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(lineHeight))
                        }
                    }
                }
            }
            actions?.invoke(this)
        }
    }
}
