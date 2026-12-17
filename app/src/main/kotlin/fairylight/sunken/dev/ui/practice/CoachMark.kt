package fairylight.sunken.dev.ui.practice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.common.TallestOf
import fairylight.sunken.dev.ui.common.liveArea

/** One step of a practice guide: what to do now, and the ways on. */
class CoachMark(
    val title: String?,
    val text: String,
    val primaryLabel: String,
    val onPrimary: () -> Unit,
    val secondaryLabel: String? = null,
    val onSecondary: () -> Unit = {},
)

/**
 * A guide's card showing step [current] of [count]. Texts and buttons each keep the room of the
 * longest step ([TallestOf]), so nothing around the card moves. The texts are one live region
 * that is there for every step, so each new step is announced and TalkBack users follow along;
 * the buttons sit outside it, as stops of their own.
 */
@Composable
fun CoachSteps(count: Int, current: Int, step: @Composable (Int) -> CoachMark) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TallestOf(count, current, Modifier.fillMaxWidth().liveArea()) { index ->
                val mark = step(index)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (mark.title != null) Text(mark.title, style = MaterialTheme.typography.titleMedium)
                    Text(mark.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 4.dp))
                }
            }
            TallestOf(count, current, Modifier.fillMaxWidth()) { index ->
                val mark = step(index)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
                    if (mark.secondaryLabel != null) TextButton(onClick = mark.onSecondary) { Text(mark.secondaryLabel) }
                    Button(onClick = mark.onPrimary) { Text(mark.primaryLabel) }
                }
            }
        }
    }
}
