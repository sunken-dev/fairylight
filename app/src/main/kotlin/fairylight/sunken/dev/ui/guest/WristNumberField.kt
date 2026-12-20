package fairylight.sunken.dev.ui.guest

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import fairylight.sunken.dev.ui.common.liftAboveKeyboard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.R

/**
 * Optional wrist number or name after an alert, as the event asks; it never delays the alert itself.
 * The caller keeps [value], so what is typed outlives the field. [liftsAboveKeyboard] is off only
 * for a copy that is measured, never shown.
 */
@Composable
fun WristNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    identity: GuestIdentity = GuestIdentity.WRIST_NUMBER,
    liftsAboveKeyboard: Boolean = true,
) {
    val submit = { if (value.isNotBlank()) onSubmit(value) }
    val byName = identity.allowsName
    val (labelText, sendText) = when (identity) {
        GuestIdentity.NAME -> R.string.name_label to R.string.name_send
        GuestIdentity.WRIST_NUMBER -> R.string.wrist_label to R.string.wrist_send
        GuestIdentity.NAME_OR_NUMBER -> R.string.name_or_number_label to R.string.name_or_number_send
    }
    // The field with its send arrow rises above the keyboard.
    Box(if (liftsAboveKeyboard) modifier.liftAboveKeyboard(MaterialTheme.colorScheme.surfaceContainerHigh) else modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = { onValueChange(typed(identity, it)) },
            label = { Text(stringResource(labelText)) },
            singleLine = true,
            keyboardOptions = if (byName) {
                KeyboardOptions(keyboardType = KeyboardType.Text, capitalization = KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Send)
            } else {
                KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Send)
            },
            keyboardActions = KeyboardActions(onSend = { submit() }),
            trailingIcon = {
                // An arrow, not the paper plane of the "Sent" status above it; in the accent colour once there is something to send.
                IconButton(
                    onClick = submit,
                    enabled = value.isNotBlank(),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary,
                        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    ),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = stringResource(sendText))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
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
            KeyboardOptions(keyboardType = KeyboardType.Number)
        },
        modifier = modifier.fillMaxWidth(),
    )
}
