package fairylight.sunken.dev.ui.emoji

import android.content.Context
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.EmojiSupportMatch
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material3.ripple
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import android.graphics.Paint
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import fairylight.sunken.dev.ui.common.announces
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.core.graphics.PaintCompat
import fairylight.sunken.dev.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Reads the catalog once, in its own [scope], so a caller that stops waiting (a sheet closed while
 * it loads) never throws the work away; [cached] once read.
 */
class EmojiCatalogLoader(private val scope: CoroutineScope, private val read: suspend () -> EmojiCatalog) {
    @Volatile
    var cached: EmojiCatalog? = null
        private set

    private val reading: Deferred<EmojiCatalog> by lazy { scope.async { read().also { cached = it } } }

    /** Starts reading, e.g. when the chat opens, so the picker has the catalog at hand. */
    fun preload() {
        reading.start()
    }

    suspend fun load(): EmojiCatalog = reading.await()
}

/** The catalog the app ships, read once per process off the main thread, without the emojis this phone cannot draw. */
object EmojiCatalogs {
    @Volatile
    private var loader: EmojiCatalogLoader? = null

    fun of(context: Context): EmojiCatalogLoader = loader ?: synchronized(this) {
        // The application, never a screen: the loader lives as long as the process.
        val app = context.applicationContext
        loader ?: EmojiCatalogLoader(CoroutineScope(SupervisorJob() + Dispatchers.IO)) { readShipped(app) }.also { loader = it }
    }

    private fun readShipped(context: Context): EmojiCatalog {
        val paint = Paint()
        return context.assets.open(CATALOG).bufferedReader().useLines { lines -> EmojiCatalog.parse(lines) { PaintCompat.hasGlyph(paint, it) } }
    }

    private const val CATALOG = "emoji/catalog.tsv"
}

/** A catalog given to the pickers below instead of the shipped one, e.g. a small one in tests. */
val LocalEmojiCatalog = staticCompositionLocalOf<EmojiCatalog?> { null }

/** The shipped catalog (or [LocalEmojiCatalog]): at once when it was read before, else null until it is. */
@Composable
fun rememberEmojiCatalog(): EmojiCatalog? {
    LocalEmojiCatalog.current?.let { return it }
    val loader = EmojiCatalogs.of(LocalContext.current)
    return produceState(loader.cached, loader) { value = loader.load() }.value
}

/** Emojis act as icons: a fixed size, so large text never pushes them out of their place. */
@Composable
fun emojiSize(size: Dp): TextUnit = with(LocalDensity.current) { size.toSp() }

/**
 * Every emoji to choose from, by group with a row to jump between groups, or as found by the search
 * field (English and German keywords, EmojiCatalog.search). A long press offers the skin tones. It
 * opens at half the screen and grows when dragged up or when the search starts. Picking one hands
 * it to [onPick] at once, then slides the sheet away and calls [onDismiss], as every other way of
 * closing it does. [catalog] null: still being read.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmojiPickerSheet(title: String, onPick: (String) -> Unit, onDismiss: () -> Unit, catalog: EmojiCatalog? = rememberEmojiCatalog()) {
    // Half of a short screen (a phone held sideways) leaves no room for a single row of emojis.
    val short = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < SHORT_SCREEN
    // A new state when the phone turns across that line: the half height saved upright is not allowed sideways.
    val sheet = key(short) { rememberModalBottomSheetState(skipPartiallyExpanded = short) }
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf(false) }
    val currentOnPick by rememberUpdatedState(onPick)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    // Once only: picking the same emoji again would take the reaction back. One lambda for the
    // sheet's life, so the cells need not recompose when the caller's lambdas change.
    val pick: (String) -> Unit = remember(sheet, scope) {
        { emoji ->
            if (!picked) {
                picked = true
                currentOnPick(emoji)
                scope.launch { sheet.hide() }.invokeOnCompletion { currentOnDismiss() }
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        val german = LocalConfiguration.current.locales[0].language == "de"
        val groups = stringArrayResource(R.array.emoji_groups)
        var query by rememberSaveable { mutableStateOf("") }
        val browsing = rememberLazyGridState()
        // Search results have their own scroll position, so each search starts at its best match.
        val searching = rememberLazyGridState()
        val focusManager = LocalFocusManager.current
        // Every tap on the search grows the sheet, also one on the field that has the cursor already.
        val searchTaps = remember { MutableInteractionSource() }
        LaunchedEffect(searchTaps, sheet) {
            // Each in its own coroutine: an expansion cut short by a drag must not end the listening.
            searchTaps.interactions.collect { if (it is PressInteraction.Release) launch { sheet.expand() } }
        }
        Column(Modifier.fillMaxHeight()) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { heading() })
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    searching.requestScrollToItem(0)
                },
                placeholder = { Text(stringResource(R.string.emoji_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.emoji_search_clear)) }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                interactionSource = searchTaps,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .onFocusChanged { if (it.isFocused) scope.launch { sheet.expand() } },
            )
            val found = remember(catalog, query) { if (catalog == null || query.isBlank()) null else catalog.search(query) }
            // Always there, so screen readers also hear the first count.
            Box(
                Modifier.fillMaxWidth().height(1.dp).announces(
                    when {
                        found == null -> ""
                        found.isEmpty() -> stringResource(R.string.emoji_none)
                        else -> pluralStringResource(R.plurals.emoji_found, found.size, found.size)
                    },
                ),
            )
            if (catalog == null) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Column
            }
            val byGroup = remember(catalog) { catalog.entries.groupBy { it.group }.toSortedMap() }
            // Where each group's heading is in the grid: one heading item before its emojis.
            val headingAt = remember(byGroup) {
                var index = 0
                byGroup.mapValues { (_, entries) -> index.also { index += 1 + entries.size } }
            }
            // The group of the first emoji fully in sight (pinned headings aside), marked in the row while scrolling.
            val shownGroup by remember(headingAt) {
                derivedStateOf {
                    val first = browsing.layoutInfo.visibleItemsInfo.firstOrNull { it.contentType == EMOJI && it.offset.y >= 0 }?.index ?: 0
                    headingAt.entries.lastOrNull { it.value <= first }?.key
                }
            }
            if (found == null) {
                // Spread over the width while they fit; on narrow screens the row scrolls.
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                val spread = maxWidth >= GROUP_BUTTON * byGroup.size
                Row(if (spread) Modifier.fillMaxWidth() else Modifier.horizontalScroll(rememberScrollState())) {
                    byGroup.keys.forEach { group ->
                        GroupButton(GROUP_ICONS[group], groups[group], selected = group == shownGroup, modifier = if (spread) Modifier.weight(1f) else Modifier) {
                            // Grown too: half open, a group near the end would sit below the screen's edge.
                            scope.launch { sheet.expand() }
                            scope.launch { browsing.scrollToItem(headingAt.getValue(group)) }
                        }
                    }
                }
                }
            } else if (found.isEmpty()) {
                Text(
                    stringResource(R.string.emoji_none),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    // Said by the announcer above, not a second time.
                    modifier = Modifier.padding(24.dp).clearAndSetSemantics {},
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(CELL),
                state = if (found == null) browsing else searching,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (found != null) {
                    items(found, key = { it.emoji }, contentType = { EMOJI }) { EmojiCell(it, german, pick) }
                } else {
                    byGroup.forEach { (group, entries) ->
                        // Stays on top while its emojis scroll, on the sheet's colour so they pass under it.
                        stickyHeader(key = "group-$group", contentType = HEADING) {
                            Text(
                                groups[group],
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                                    .background(BottomSheetDefaults.ContainerColor)
                                    .padding(horizontal = 8.dp, vertical = 8.dp)
                                    .semantics { heading() },
                            )
                        }
                        items(entries, key = { it.emoji }, contentType = { EMOJI }) { EmojiCell(it, german, pick) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupButton(icon: String, name: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.height(GROUP_BUTTON).widthIn(min = GROUP_BUTTON)
            .clip(RoundedCornerShape(GROUP_BUTTON / 2))
            .then(if (selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = name
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(icon, style = PickerEmoji, fontSize = emojiSize(20.dp), modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun EmojiCell(entry: EmojiEntry, german: Boolean, onPick: (String) -> Unit) {
    var choosingTone by remember { mutableStateOf(false) }
    val toned = entry.variants.isNotEmpty()
    Box(
        Modifier.fillMaxWidth().height(CELL)
            // A round ripple of its own, so no clipping layer per cell is needed.
            .combinedClickable(
                interactionSource = null,
                indication = ripple(bounded = false, radius = CELL / 2),
                onLongClickLabel = stringResource(R.string.emoji_skin_tones).takeIf { toned },
                onLongClick = { choosingTone = true }.takeIf { toned },
                onClick = { onPick(entry.emoji) },
            )
            .semantics {
                contentDescription = entry.name(german)
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(entry.emoji, style = PickerEmoji, fontSize = emojiSize(28.dp), modifier = Modifier.clearAndSetSemantics {})
        if (choosingTone) {
            SkinTones(entry, german, onPick = {
                choosingTone = false
                onPick(it)
            }, onDismiss = { choosingTone = false })
        }
    }
}

/** The emoji and its skin tones in a row over it. */
@Composable
private fun SkinTones(entry: EmojiEntry, german: Boolean, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val tones = stringArrayResource(R.array.emoji_tones)
    val gap = with(LocalDensity.current) { 4.dp.roundToPx() }
    val above = remember(gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val x = anchorBounds.center.x - popupContentSize.width / 2
                val y = (anchorBounds.top - gap - popupContentSize.height).takeIf { it >= 0 } ?: (anchorBounds.bottom + gap)
                return IntOffset(x.coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width)), y.coerceIn(0, maxOf(0, windowSize.height - popupContentSize.height)))
            }
        }
    }
    Popup(popupPositionProvider = above, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 6.dp) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                (listOf(entry.emoji) + entry.variants).forEach { emoji ->
                    val tone = emoji.codePoints().toArray().firstOrNull { it in SKIN_TONES }
                    val label = if (tone == null) entry.name(german) else stringResource(R.string.emoji_with_tone, entry.name(german), tones[tone - SKIN_TONES.first])
                    Box(
                        Modifier.size(CELL).clip(CircleShape).combinedClickable(role = Role.Button, onClick = { onPick(emoji) }).semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(emoji, style = PickerEmoji, fontSize = emojiSize(28.dp), modifier = Modifier.clearAndSetSemantics {})
                    }
                }
            }
        }
    }
}

private val CELL = 44.dp

/**
 * Windows less tall than this open the picker at full height: half of them leaves room for one row
 * of emojis at most, as on a phone held sideways, also with a small display size (about 485 dp).
 */
private val SHORT_SCREEN = 600.dp
private val GROUP_BUTTON = 40.dp
private const val EMOJI = 0
private const val HEADING = 1

/**
 * For the picker's emojis: the catalog only holds what this phone draws itself, so EmojiCompat has
 * nothing to replace and is skipped for each of the many cells.
 */
private val PickerEmoji = TextStyle(platformStyle = PlatformTextStyle(emojiSupportMatch = EmojiSupportMatch.None))


/** One emoji standing for each group, in the order of the groups. */
private val GROUP_ICONS = listOf("😀", "👋", "🐻", "🍔", "✈️", "⚽", "💡", "🔣", "🏁")

/** Unicode's five skin tone modifiers, light to dark. */
private val SKIN_TONES = 0x1F3FB..0x1F3FF
