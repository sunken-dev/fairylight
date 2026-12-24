package fairylight.sunken.dev.ui.common

import android.icu.text.BreakIterator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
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

/** The user as a circle with the first letter of [name], or a person while no name is set. Only drawn: what holds it says what it is. */
@Composable
fun AccountIcon(name: String?, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val colors = MaterialTheme.colorScheme
    val initial = initialOf(name)
    Box(modifier.size(size).background(colors.primaryContainer, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        if (initial == null) {
            Icon(Icons.Filled.Person, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(size * 0.625f))
        } else {
            // Sized by the circle, not by the font scale, so it always fits.
            val fontSize = with(LocalDensity.current) { (size * 0.5f).toSp() }
            Text(initial, color = colors.onPrimaryContainer, fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        }
    }
}

/** The way to the Profile page, at the end of every home's top bar. */
@Composable
fun AccountButton(name: String?, onClick: () -> Unit) {
    val label = stringResource(R.string.settings_title)
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) { AccountIcon(name) }
}
