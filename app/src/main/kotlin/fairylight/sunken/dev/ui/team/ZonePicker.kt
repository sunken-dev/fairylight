package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import fairylight.sunken.dev.ui.common.ChoiceChips

/** All zones at once as bordered pills with a radio dot that wrap onto further lines, so a name is never broken and picking is one look and one tap. */
@Composable
fun ZonePicker(zones: List<String>, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    ChoiceChips<Int?>(
        options = zones.indices.toList(),
        selected = selected,
        label = { zones[it!!] },
        onSelect = { onSelect(it!!) },
        modifier = modifier,
    )
}
