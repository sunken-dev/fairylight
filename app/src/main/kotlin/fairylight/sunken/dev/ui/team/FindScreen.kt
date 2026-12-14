package fairylight.sunken.dev.ui.team

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.padding
import fairylight.core.ble.Trend
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.common.CenteredColumn
import fairylight.sunken.dev.ui.debug.MeterCard

/** Warmer/colder towards the guest who called; when not heard, the zone is the fallback (spec). */
@Composable
fun FindScreen(trend: Trend, signal: Int?, zone: String?, onBack: () -> Unit, guessing: Boolean = false) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = stringResource(R.string.find_title),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back)) }
                },
            )
        },
    ) { padding ->
        CenteredColumn(Modifier.padding(padding)) {
            MeterCard(trend, signal)
            if (guessing) Text(stringResource(R.string.find_guessing), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Text(
                if (trend == Trend.LOST) {
                    if (zone != null) stringResource(R.string.find_lost_zone, zone) else stringResource(R.string.find_lost)
                } else {
                    stringResource(R.string.find_hint)
                },
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}
