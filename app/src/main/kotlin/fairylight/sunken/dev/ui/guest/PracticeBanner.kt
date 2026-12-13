package fairylight.sunken.dev.ui.guest

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R

/** Pinned below the top bar in practice, in its own colours, so it can never scroll away. */
@Composable
fun PracticeBanner() {
    GuestStatusCard(
        stringResource(R.string.practice_banner),
        StatusTone.PRACTICE,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
