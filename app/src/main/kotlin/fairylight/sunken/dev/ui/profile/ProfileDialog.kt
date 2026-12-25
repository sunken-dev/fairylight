package fairylight.sunken.dev.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.ChoiceChips
import fairylight.sunken.dev.ui.common.dialogWidth
import fairylight.sunken.dev.profile.UserProfile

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
    val width = dialogWidth()
    AlertDialog(
        onDismissRequest = { onDismiss?.invoke() },
        title = { Text(stringResource(R.string.profile_title)) },
        text = {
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
                Row(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    nameField(Modifier.weight(3f))
                    pronounFields(Modifier.weight(5f))
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    nameField(Modifier.fillMaxWidth())
                    pronounFields(Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            TextButton(enabled = UserProfile.validName(name), onClick = { onSave(UserProfile(name.trim(), pronouns)) }) {
                Text(stringResource(R.string.team_profile_save))
            }
        },
        dismissButton = onDismiss?.let { dismiss -> { TextButton(onClick = dismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } } },
        modifier = width.modifier,
        properties = width.properties,
    )
}

private fun typedName(text: String) = cut(UserProfile.onlyNameCharacters(text), UserProfile.MAX_NAME_LENGTH)

/** Keeps at most [max] UTF-16 units without splitting a character in two. */
private fun cut(text: String, max: Int): String =
    if (text.length <= max) text else text.take(if (Character.isHighSurrogate(text[max - 1])) max - 1 else max)

private const val NONE = "-"
private const val OTHER = "+"
