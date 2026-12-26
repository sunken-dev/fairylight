package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.theme.card

/**
 * The one look of a problem the user should fix: warning colours (calm ones unless [urgent]), icon and text, and the fix as a
 * text button inside the card, below the text so it never squeezes it. Without [actionLabel] the
 * card only informs. Inside a [liveArea] the banner is [inLiveArea]: its text is merged into that
 * area's stop, and its fix, a stop of its own, names the warning in its click label, which screen
 * readers say only on the fix itself, so the area's announcement says the warning once.
 */
@Composable
fun WarningBanner(
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    inLiveArea: Boolean = false,
    /** False for a hint that can wait: calm colours, so red stays for what has to be done now. */
    urgent: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth().then(if (inLiveArea) Modifier else Modifier.semantics(mergeDescendants = true) {}),
        shape = MaterialTheme.shapes.card,
        colors = if (urgent) {
            CardDefaults.cardColors(containerColor = colors.errorContainer, contentColor = colors.onErrorContainer)
        } else {
            CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh, contentColor = colors.onSurface)
        },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = if (actionLabel != null) 4.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (urgent) Icons.Filled.Warning else Icons.Filled.Info, contentDescription = null)
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
            if (actionLabel != null) {
                TextButton(
                    onClick = onAction,
                    colors = ButtonDefaults.textButtonColors(contentColor = if (urgent) colors.onErrorContainer else colors.primary),
                    modifier = Modifier.align(Alignment.End).then(
                        if (inLiveArea) Modifier.semantics { onClick(label = "$actionLabel. $text") { onAction(); true } } else Modifier,
                    ),
                ) { Text(actionLabel) }
            }
        }
    }
}
