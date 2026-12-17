package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import fairylight.core.team.MissingPerson
import fairylight.sunken.dev.R

/** A missing person: red until someone taps Found, then it says who found them; dimmed while [pending] its undo window. */
@Composable
internal fun MissingCard(person: MissingPerson, onFound: () -> Unit, pending: Boolean = false) {
    FeedCardLayout(
        modifier = if (pending) Modifier.alpha(PENDING_ALPHA) else Modifier,
        icon = painterResource(R.drawable.ic_kind_missing),
        title = stringResource(R.string.missing_card_title, person.who),
        time = clockTime(person.atWall),
        second = person.note.ifBlank { null },
        third = if (person.open) stringResource(R.string.missing_reported_by, person.by) else stringResource(R.string.missing_found_by, person.foundBy ?: ""),
        urgent = person.open,
        actions = if (pending) {
            { PendingText(stringResource(R.string.team_pending_found)) }
        } else if (person.open) {
            { Button(onClick = onFound, colors = urgentButtonColors(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.missing_found)) } }
        } else {
            null
        },
    )
}
