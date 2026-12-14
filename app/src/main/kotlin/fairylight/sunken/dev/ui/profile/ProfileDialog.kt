package fairylight.sunken.dev.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.focusOnShow
import fairylight.sunken.dev.profile.UserProfile

/** Name (any nickname) and optional pronouns, shown to the team with reports and calls. */
@Composable
fun ProfileDialog(initial: UserProfile?, onSave: (UserProfile) -> Unit, onDismiss: (() -> Unit)?) {
    val presets = stringArrayResource(R.array.pronoun_presets).toList()
    var name by rememberSaveable { mutableStateOf(initial?.name ?: "") }
    val initialChoice = when (val p = initial?.pronouns) {
        null -> NONE
        in presets -> p
        else -> OTHER
    }
    var choice by rememberSaveable { mutableStateOf(initialChoice) }
    var other by rememberSaveable { mutableStateOf(if (initialChoice == OTHER) initial?.pronouns ?: "" else "") }
    val pronouns = when (choice) {
        NONE -> null
        OTHER -> other.trim().takeIf { it.isNotEmpty() }
        else -> choice
    }
    AlertDialog(
        onDismissRequest = { onDismiss?.invoke() },
        title = { Text(stringResource(R.string.profile_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = cut(it.filterNot(Char::isISOControl), UserProfile.MAX_NAME_LENGTH) },
                    label = { Text(stringResource(R.string.profile_name)) },
                    supportingText = { Text(stringResource(R.string.profile_name_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth().focusOnShow(),
                )
                Text(stringResource(R.string.profile_pronouns), style = MaterialTheme.typography.titleSmall)
                Column(Modifier.selectableGroup()) {
                    val options = listOf(NONE to stringResource(R.string.profile_pronouns_none)) + presets.map { it to it } +
                        listOf(OTHER to stringResource(R.string.profile_pronouns_other))
                    options.forEach { (key, label) ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected = choice == key, role = Role.RadioButton, onClick = { choice = key }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = choice == key, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
                        }
                    }
                }
                if (choice == OTHER) {
                    OutlinedTextField(
                        value = other,
                        onValueChange = { other = cut(it.filterNot(Char::isISOControl), UserProfile.MAX_PRONOUNS_LENGTH) },
                        label = { Text(stringResource(R.string.profile_pronouns_own)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = UserProfile.validName(name), onClick = { onSave(UserProfile(name.trim(), pronouns)) }) {
                Text(stringResource(R.string.team_profile_save))
            }
        },
        dismissButton = onDismiss?.let { dismiss -> { TextButton(onClick = dismiss) { Text(stringResource(R.string.bulb_confirm_cancel)) } } },
    )
}

/** Keeps at most [max] UTF-16 units without splitting a character in two. */
private fun cut(text: String, max: Int): String =
    if (text.length <= max) text else text.take(if (Character.isHighSurrogate(text[max - 1])) max - 1 else max)

private const val NONE = "-"
private const val OTHER = "+"
