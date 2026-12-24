package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.theme.card

/** One tile of a [TileGrid]; with [opensPage] it leads to a page of its own and has an outline and an arrow instead of a fill. */
data class TileSpec(val icon: ImageVector, val title: String, val summary: String?, val opensPage: Boolean = false, val onClick: () -> Unit)

/** The arrow's tag, for tests: it is only drawn, never announced. */
internal const val TILE_ARROW = "tile-arrow"

/**
 * Tiles in equal columns, two upright and up to three held sideways, all in a row equally tall. With
 * large text there are only as many columns as leave every word whole. Of an odd number of tiles in
 * two columns the first has the whole width.
 */
@Composable
fun TileGrid(tiles: List<TileSpec>, modifier: Modifier = Modifier) {
    val window = LocalWindowInfo.current.containerDpSize
    val most = minOf(if (window.width > window.height) 3 else 2, tiles.size).coerceAtLeast(1)
    val measurer = rememberTextMeasurer()
    val titleStyle = MaterialTheme.typography.titleMedium
    val summaryStyle = MaterialTheme.typography.bodyMedium
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val columns = remember(tiles.map { it.title to it.summary }, most, maxWidth, density, titleStyle, summaryStyle) {
            val longest = tiles.flatMap { tile ->
                tile.title.split(' ').map { measurer.measure(it, titleStyle).size.width } + tile.summary.orEmpty().split(' ').map { measurer.measure(it, summaryStyle).size.width }
            }.max()
            (most downTo 2).firstOrNull { count ->
                val text = with(density) { ((maxWidth - TILE_GAP * (count - 1)) / count - TILE_PADDING * 2).toPx() }
                longest <= text
            } ?: 1
        }
        val rows = if (columns == 2 && tiles.size % 2 == 1) listOf(tiles.take(1)) + tiles.drop(1).chunked(2) else tiles.chunked(columns)
        Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                    row.forEach { Tile(it, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

@Composable
private fun Tile(tile: TileSpec, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = tile.onClick,
        shape = MaterialTheme.shapes.card,
        color = if (tile.opensPage) Color.Transparent else colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = if (tile.opensPage) BorderStroke(1.dp, colors.outlineVariant) else null,
        modifier = modifier.heightIn(min = 112.dp).semantics { role = Role.Button },
    ) {
        Column(Modifier.padding(TILE_PADDING)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                IconBadge(tile.icon, colors.primaryContainer, colors.onPrimaryContainer)
                if (tile.opensPage) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, modifier = Modifier.testTag(TILE_ARROW))
            }
            Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
            Text(tile.title, style = MaterialTheme.typography.titleMedium)
            if (tile.summary != null) Text(tile.summary, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

private val TILE_GAP = 8.dp
private val TILE_PADDING = 14.dp
