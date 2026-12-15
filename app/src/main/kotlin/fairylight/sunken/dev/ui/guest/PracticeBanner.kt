package fairylight.sunken.dev.ui.guest

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.theme.Lavender

/** Practice title for the top bar: the "nothing is sent" note sits under it, so it is always in view without taking room from the screen. */
@Composable
fun PracticeTitle() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(stringResource(R.string.settings_practice), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.practice_banner), style = MaterialTheme.typography.labelMedium, color = Lavender)
    }
}
