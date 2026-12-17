package fairylight.sunken.dev.ui.guest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.MaterialTheme
import fairylight.sunken.dev.ui.common.liftAboveKeyboard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.R

/** Optional wrist number or name after an alert, as the event asks; it never delays the alert itself. */
@Composable
fun WristNumberField(
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    identity: GuestIdentity = GuestIdentity.WRIST_NUMBER,
    initial: String? = null,
) {
    var value by rememberSaveable { mutableStateOf(if (identity.allowsName) identity.limit(initial ?: "") else "") }
    val submit = { if (value.isNotBlank()) onSubmit(value) }
    val byName = identity.allowsName
    val (labelText, sendText) = when (identity) {
        GuestIdentity.NAME -> R.string.name_label to R.string.name_send
        GuestIdentity.WRIST_NUMBER -> R.string.wrist_label to R.string.wrist_send
        GuestIdentity.NAME_OR_NUMBER -> R.string.name_or_number_label to R.string.name_or_number_send
    }
    Column(modifier.liftAboveKeyboard(MaterialTheme.colorScheme.surfaceContainerHigh), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = typed(identity, it) },
            label = { Text(stringResource(labelText)) },
            supportingText = { Text(stringResource(R.string.wrist_hint)) },
            singleLine = true,
            keyboardOptions = if (byName) {
                KeyboardOptions(keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Send)
            } else {
                KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Send)
            },
            keyboardActions = KeyboardActions(onSend = { submit() }),
            // Sending right next to the input stays visible while the keyboard covers the screen below.
            trailingIcon = {
                IconButton(onClick = submit, enabled = value.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(sendText))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        FilledTonalButton(onClick = submit, enabled = value.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(sendText))
        }
    }
}

/**
 * What the field keeps while typing: digits for wrist numbers, otherwise text without control characters.
 * Final cleaning happens on sending (GuestIdentity.limit); here only keep it short without halving a character.
 */
internal fun typed(identity: GuestIdentity, input: String): String {
    val allowed = if (identity.allowsName) input.filterNot(Char::isISOControl) else input.filter(Char::isDigit)
    val end = if (allowed.length > identity.maxLength && Character.isHighSurrogate(allowed[identity.maxLength - 1])) identity.maxLength - 1 else identity.maxLength
    return allowed.take(end)
}

/** The wristband number (or name) given ahead, sent with every call of tonight's event. */
@Composable
fun SavedWristNumberInput(identity: GuestIdentity, value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(typed(identity, it)) },
        label = { Text(stringResource(if (identity.allowsName) R.string.name_or_number_label else R.string.wrist_label)) },
        supportingText = { Text(stringResource(R.string.wrist_ahead_hint)) },
        singleLine = true,
        keyboardOptions = if (identity.allowsName) {
            KeyboardOptions(keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false)
        } else {
            KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        },
        modifier = modifier.fillMaxWidth(),
    )
}
