package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.core.team.MissingPerson
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.theme.AlarmContainer
import fairylight.sunken.dev.ui.theme.card

/** A missing person: red with Found beside it until someone taps that, then it says who found them; dimmed while [pending] its undo window. */
@Composable
internal fun MissingCard(person: MissingPerson, onFound: () -> Unit, pending: Boolean = false) {
    if (person.open) {
        OpenMissingCard(person, onFound, pending)
    } else {
        FeedCardLayout(
            icon = painterResource(R.drawable.ic_kind_missing),
            title = stringResource(R.string.missing_card_title, person.who),
            time = clockTime(person.atWall),
            second = person.note.ifBlank { null },
            third = stringResource(R.string.missing_found_by, person.foundBy ?: ""),
        )
    }
}

@Composable
private fun OpenMissingCard(person: MissingPerson, onFound: () -> Unit, pending: Boolean) {
    Surface(
        shape = MaterialTheme.shapes.card,
        color = AlarmContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth().then(if (pending) Modifier.alpha(PENDING_ALPHA) else Modifier),
    ) {
        // Found wraps below a description that needs the width for itself.
        FlowRow(
            Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
                KindBadge(painterResource(R.drawable.ic_kind_missing), urgent = true)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(stringResource(R.string.missing_card_title, person.who), style = MaterialTheme.typography.titleMedium)
                    if (person.note.isNotBlank()) Text(person.note, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.missing_reported_by, person.by) + " · " + clockTime(person.atWall), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (pending) PendingText(stringResource(R.string.team_pending_found)) else CardButton(stringResource(R.string.missing_found), onFound, urgent = true, main = true)
            }
        }
    }
}
