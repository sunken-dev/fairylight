package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fairylight.core.team.MissingPerson
import fairylight.sunken.dev.R

/** A missing person: red until someone taps Found, then it says who found them. */
@Composable
internal fun MissingCard(person: MissingPerson, onFound: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        border = feedCardBorder(person.open),
        colors = CardDefaults.cardColors(
            containerColor = if (person.open) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (person.open) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                KindBadge(painterResource(R.drawable.ic_kind_missing), urgent = person.open)
                Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.missing_card_title, person.who), style = if (person.open) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
                    if (person.note.isNotBlank()) Text(person.note, style = MaterialTheme.typography.bodyLarge)
                    Text("${clockTime(person.atWall)} · ${person.by}", style = MaterialTheme.typography.bodyMedium.merge(TabularNumbers))
                    if (!person.open) Text(stringResource(R.string.missing_found_by, person.foundBy ?: ""), style = MaterialTheme.typography.titleSmall)
                }
            }
            if (person.open) {
                Button(onClick = onFound, colors = urgentButtonColors(), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.missing_found)) }
            }
        }
    }
}
