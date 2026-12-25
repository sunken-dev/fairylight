package fairylight.sunken.dev.ui.common

import android.icu.text.BreakIterator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R

/** The first character of [name] as people see it (an emoji of several parts is one), in capitals; null without a name. */
internal fun initialOf(name: String?): String? {
    val trimmed = name?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val characters = BreakIterator.getCharacterInstance().apply { setText(trimmed) }
    return trimmed.substring(0, characters.next()).uppercase()
}

/**
 * The user as a circle with the first letter of [name], or a person while no name is set. A team member's
 * status shows as a dot at the lower corner, green while free and purple while [busy], when the circle is
 * also only an outline; null: no dot. Only drawn: what holds it says what it is.
 */
@Composable
fun AccountIcon(name: String?, modifier: Modifier = Modifier, size: Dp = 32.dp, busy: Boolean? = null) {
    val colors = MaterialTheme.colorScheme
    val initial = initialOf(name)
    val circle = if (busy == true) Modifier.border(2.dp, colors.secondary, CircleShape) else Modifier.background(colors.primaryContainer, CircleShape)
    val content = if (busy == true) colors.onSecondaryContainer else colors.onPrimaryContainer
    // Grows with a large circle, so the status stays as easy to see.
    val dotSize = maxOf(10.dp, size * 0.2f)
    Box(modifier.size(size).clearAndSetSemantics {}) {
        Box((if (busy == null) Modifier else Modifier.dotCutOut(dotSize)).fillMaxSize().then(circle), contentAlignment = Alignment.Center) {
            if (initial == null) {
                Icon(Icons.Filled.Person, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.625f))
            } else {
                // Sized by the circle, not by the font scale, so it always fits.
                val fontSize = with(LocalDensity.current) { (size * 0.5f).toSp() }
                Text(initial, color = content, fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            }
        }
        if (busy != null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(DotGap).size(dotSize).background(if (busy) colors.secondary else colors.tertiary, CircleShape))
        }
    }
}

private val DotGap = 2.dp

/** Leaves out the place of the dot and a gap around it, so whatever is behind the icon shows between dot and circle. */
private fun Modifier.dotCutOut(dotSize: Dp) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val radius = (dotSize / 2 + DotGap).toPx()
    drawCircle(Color.Black, radius, center = Offset(size.width - radius, size.height - radius), blendMode = BlendMode.Clear)
}

/** The circle's tag in the button, for tests that measure it. */
internal const val ACCOUNT_ICON = "account-icon"

/** The way to the Profile page, at the end of every home's top bar; on a team phone it tells whether the user is [busy]. */
@Composable
fun AccountButton(name: String?, onClick: () -> Unit, busy: Boolean? = null, iconSize: Dp = 32.dp) {
    val label = stringResource(
        when (busy) {
            null -> R.string.settings_title
            false -> R.string.settings_title_free
            true -> R.string.settings_title_busy
        },
    )
    val buttonSize = maxOf(iconSize, 48.dp)
    // No IconButton: that cuts its content to a circle, and with it the dot at the corner of a large icon.
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(buttonSize)
            .clickable(interactionSource = null, indication = ripple(bounded = false, radius = buttonSize / 2), role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
    ) {
        AccountIcon(name, Modifier.testTag(ACCOUNT_ICON), size = iconSize, busy = busy)
    }
}
