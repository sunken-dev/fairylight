package fairylight.sunken.dev.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import fairylight.sunken.dev.R
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.ui.common.ChoiceChips
import fairylight.sunken.dev.ui.common.dialogWidth

/** Name (any nickname) and optional pronouns, shown to the team with reports and calls. */
@Composable
fun ProfileDialog(initial: UserProfile?, onSave: (UserProfile) -> Unit, onDismiss: (() -> Unit)?) {
    val any = stringResource(R.string.profile_pronouns_any_shown)
    val pronounSets = stringArrayResource(R.array.pronoun_presets).toList()
    var name by rememberSaveable { mutableStateOf(typedName(initial?.name.orEmpty())) }
    val initialChoice = when (val p = initial?.pronouns) {
        null -> NONE
        any, in pronounSets -> p
        else -> OTHER
    }
    var choice by rememberSaveable { mutableStateOf(initialChoice) }
    var other by rememberSaveable { mutableStateOf(if (initialChoice == OTHER) initial?.pronouns ?: "" else "") }
    val pronouns = when (choice) {
        NONE -> null
        OTHER -> other.trim().takeIf { it.isNotEmpty() }
        else -> choice
    }
    TypingDialog(
        title = stringResource(R.string.profile_title),
        onDismiss = { onDismiss?.invoke() },
        buttons = {
            onDismiss?.let { TextButton(onClick = it) { Text(stringResource(R.string.bulb_confirm_cancel)) } }
            TextButton(enabled = UserProfile.validName(name), onClick = { onSave(UserProfile(name.trim(), pronouns)) }) {
                Text(stringResource(R.string.team_profile_save))
            }
        },
    ) {
        val window = LocalWindowInfo.current.containerDpSize
        val sideways = window.width > window.height
        val nameField = @Composable { modifier: Modifier ->
            OutlinedTextField(
                value = name,
                onValueChange = { name = typedName(it) },
                label = { Text(stringResource(R.string.profile_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false),
                modifier = modifier,
            )
        }
        val pronounFields = @Composable { modifier: Modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.profile_pronouns), style = MaterialTheme.typography.titleSmall)
                val none = stringResource(R.string.profile_pronouns_none)
                val anyLabel = stringResource(R.string.profile_pronouns_any)
                val own = stringResource(R.string.profile_pronouns_other)
                val others = listOf(NONE, any, OTHER)
                ChoiceChips(
                    // The grid fills row by row: three columns held sideways, two upright.
                    options = if (sideways) pronounSets + others else others.zip(pronounSets).flatMap { it.toList() },
                    selected = choice,
                    label = { when (it) { NONE -> none; any -> anyLabel; OTHER -> own; else -> it } },
                    onSelect = { choice = it },
                    grid = true,
                )
                if (choice == OTHER) {
                    OutlinedTextField(
                        value = other,
                        onValueChange = { other = cut(it.filterNot(Char::isISOControl), UserProfile.MAX_OWN_PRONOUNS_LENGTH) },
                        label = { Text(stringResource(R.string.profile_pronouns_own)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        // Held sideways the height is short: the name stands beside the pronouns, so every choice shows without scrolling.
        if (sideways) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                nameField(Modifier.weight(3f))
                pronounFields(Modifier.weight(5f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                nameField(Modifier.fillMaxWidth())
                pronounFields(Modifier.fillMaxWidth())
            }
        }
    }
}

/**
 * Looks like an AlertDialog, but stays between the status bar and the keyboard by itself: otherwise Android moves the whole window to show the field, and again with every key.
 * Typing in a short window (a phone held sideways), the title goes and the [buttons] follow the [content] in
 * its scrolling part, so there is room for the field.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TypingDialog(title: String, onDismiss: () -> Unit, buttons: @Composable () -> Unit, content: @Composable () -> Unit) {
    val width = dialogWidth()
    BasicAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.safeDrawingPadding().then(width.modifier),
        properties = DialogProperties(usePlatformDefaultWidth = width.properties.usePlatformDefaultWidth, decorFitsSystemWindows = false),
    ) {
        val cramped = LocalWindowInfo.current.containerDpSize.height < SHORT_WINDOW_HEIGHT && WindowInsets.isImeVisible
        val buttonRow = @Composable {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) { buttons() }
        }
        Surface(shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor, tonalElevation = AlertDialogDefaults.TonalElevation) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = if (cramped) 8.dp else 24.dp)) {
                if (!cramped) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = AlertDialogDefaults.titleContentColor, modifier = Modifier.padding(bottom = 16.dp))
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    CompositionLocalProvider(
                        LocalContentColor provides AlertDialogDefaults.textContentColor,
                        LocalTextStyle provides MaterialTheme.typography.bodyMedium,
                        content = content,
                    )
                    if (cramped) buttonRow()
                }
                if (!cramped) Box(Modifier.padding(top = 24.dp)) { buttonRow() }
            }
        }
    }
}

/** Below this window height the keyboard leaves no room for title, field and buttons at once. */
private val SHORT_WINDOW_HEIGHT = 600.dp

private fun typedName(text: String) = cut(UserProfile.onlyNameCharacters(text), UserProfile.MAX_NAME_LENGTH)

/** Keeps at most [max] UTF-16 units without splitting a character in two. */
private fun cut(text: String, max: Int): String =
    if (text.length <= max) text else text.take(if (Character.isHighSurrogate(text[max - 1])) max - 1 else max)

private const val NONE = "-"
private const val OTHER = "+"
