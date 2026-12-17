package fairylight.sunken.dev.ui.join

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.common.BigButton
import fairylight.sunken.dev.ui.common.CenteredColumn
import fairylight.sunken.dev.ui.common.GlowingLogo

enum class Home { JOIN, GUEST, TEAM }

/** Without tonight's code there is nothing to call; the phone first joins an event. */
fun homeFor(mode: EventMode): Home = when (mode) {
    EventMode.None -> Home.JOIN
    is EventMode.Guest -> Home.GUEST
    is EventMode.Team -> Home.TEAM
}

@Composable
fun JoinEventScreen(onScan: () -> Unit, onOpenSettings: () -> Unit) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.app_name),
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
    ) { padding ->
        val texts: @Composable ColumnScope.() -> Unit = {
            Text(
                stringResource(R.string.join_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.join_text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            BigButton(stringResource(R.string.join_scan), onScan)
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val logoMax = maxHeight - 32.dp
            if (maxWidth > maxHeight) {
                // Held sideways: the logo beside the texts, so the scan button stays on screen.
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { GlowingLogo(width = minOf(220.dp, logoMax)) }
                    CenteredColumn(Modifier.weight(1f), spacing = 16.dp, content = texts)
                }
            } else {
                CenteredColumn(spacing = 16.dp) {
                    GlowingLogo(width = 220.dp)
                    texts()
                }
            }
        }
    }
}
