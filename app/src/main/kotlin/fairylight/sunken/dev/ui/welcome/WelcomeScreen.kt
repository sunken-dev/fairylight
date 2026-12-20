package fairylight.sunken.dev.ui.welcome

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.BigButton
import fairylight.sunken.dev.ui.common.CenteredColumn
import fairylight.sunken.dev.ui.common.GlowingLogo

@Composable
fun WelcomeScreen(onStart: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val title: @Composable () -> Unit = {
            Text(
                stringResource(R.string.welcome_title),
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
        }
        val text: @Composable () -> Unit = {
            Text(
                stringResource(R.string.welcome_text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        val start: @Composable () -> Unit = {
            BigButton(stringResource(R.string.welcome_start), onStart, Modifier.padding(top = 12.dp))
        }
        val room = maxHeight
        if (maxWidth > room) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    GlowingLogo(width = (room - 32.dp).coerceIn(120.dp, 260.dp))
                }
                CenteredColumn(Modifier.weight(1f)) {
                    title()
                    text()
                    start()
                }
            }
        } else {
            CenteredColumn {
                GlowingLogo(width = 260.dp)
                title()
                text()
                start()
            }
        }
    }
}
