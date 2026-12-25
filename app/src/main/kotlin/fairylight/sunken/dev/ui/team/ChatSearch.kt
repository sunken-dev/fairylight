package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import fairylight.core.MessageId
import fairylight.core.team.ChatMessage
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.focusOnShow
import fairylight.sunken.dev.ui.common.screenTitle
import fairylight.sunken.dev.ui.common.transparentBarColors
import kotlinx.coroutines.delay

/** The chat messages that contain [query], newest first; deleted ones never match, and a blank query matches nothing. */
internal fun chatMatches(messages: List<ChatMessage>, query: String): List<MessageId> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return emptyList()
    return messages.filter { !it.deleted && it.text.contains(wanted, ignoreCase = true) }.map { it.id }
}

/** [text] with every occurrence of [query] (ignoring case) in [mark]; unchanged for a blank or no query. */
internal fun marked(text: String, query: String?, mark: SpanStyle): AnnotatedString {
    val wanted = query?.trim().orEmpty()
    if (wanted.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        var from = text.indexOf(wanted, ignoreCase = true)
        while (from >= 0) {
            addStyle(mark, from, from + wanted.length)
            from = text.indexOf(wanted, from + wanted.length, ignoreCase = true)
        }
    }
}

/** The chat's overflow menu (three dots) in the team home's top bar. */
@Composable
internal fun ChatMenu(onSearch: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.chat_more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                onClick = {
                    open = false
                    onSearch()
                },
            )
        }
    }
}

/**
 * The top bar while searching the chat, in place of the title: the field, "n of m" (announced as
 * it changes; with [currentSender] and [currentText] of the match on show once the arrows or the
 * keyboard's Search key step to it, or typing pauses), arrows to older and newer matches, and a way
 * back. [position] counts from the newest match (0).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatSearchBar(
    title: String,
    query: String,
    onQuery: (String) -> Unit,
    position: Int,
    count: Int,
    onOlder: () -> Unit,
    onNewer: () -> Unit,
    onClose: () -> Unit,
    currentSender: String? = null,
    currentText: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    // The query whose match on show is said with its sender and text; while typing, only the count is.
    var describedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        delay(SEARCH_PAUSE_MILLIS)
        describedFor = query
    }
    val older = {
        describedFor = query
        onOlder()
    }
    val newer = {
        describedFor = query
        onNewer()
    }
    TopAppBar(
        // As high as the team home's title it stands in for, so the messages stay where they are.
        expandedHeight = titleWithZoneHeight(),
        navigationIcon = {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_search_close))
            }
        },
        title = {
            val style = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
            val label = stringResource(R.string.chat_search_label)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = style,
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (position < count - 1) older() }),
                decorationBox = { field ->
                    Box {
                        // Merged into the field, so screen readers read it while nothing is typed.
                        if (query.isEmpty()) Text(label, style = style, color = colors.onSurfaceVariant)
                        field()
                    }
                },
                modifier = Modifier.fillMaxWidth().focusOnShow(),
            )
        },
        actions = {
            // There also before the first letter, so the first count is announced too.
            val shown = when {
                query.isBlank() -> ""
                count == 0 -> stringResource(R.string.chat_search_none)
                else -> stringResource(R.string.chat_search_count, position + 1, count)
            }
            val said = if (describedFor == query && shown.isNotEmpty() && count > 0 && currentSender != null && currentText != null) {
                stringResource(R.string.chat_search_count_said, position + 1, count, currentSender, currentText)
            } else {
                null
            }
            Text(
                shown,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp).semantics {
                    liveRegion = LiveRegionMode.Polite
                    if (said != null) contentDescription = said
                },
            )
            IconButton(onClick = older, enabled = position < count - 1) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.chat_search_older))
            }
            IconButton(onClick = newer, enabled = position > 0) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.chat_search_newer))
            }
        },
        colors = transparentBarColors(),
        modifier = Modifier.screenTitle(title),
    )
}

/** How long typing has to pause before the match on show is said with its sender and text. */
private const val SEARCH_PAUSE_MILLIS = 1_000L
