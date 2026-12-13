package fairylight.sunken.dev.ui.guest

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.R

@Composable
fun PracticeBanner() {
    GuestStatusCard(stringResource(R.string.practice_banner), StatusTone.INFO)
}
