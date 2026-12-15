package fairylight.sunken.dev.ui.practice

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.R

/** Offers the guest or [team] tour once: on first start, on first joining a team, and after updates that change a lot. */
@Composable
fun TourOffer(team: Boolean, onStart: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.tour_offer_title)) },
        text = { Text(stringResource(if (team) R.string.tour_offer_team else R.string.tour_offer_guest)) },
        confirmButton = { Button(onClick = onStart) { Text(stringResource(R.string.tour_start)) } },
        dismissButton = { TextButton(onClick = onLater) { Text(stringResource(R.string.tour_later)) } },
    )
}
