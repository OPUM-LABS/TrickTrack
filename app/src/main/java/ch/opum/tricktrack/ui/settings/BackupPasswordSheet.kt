package ch.opum.tricktrack.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import ch.opum.tricktrack.R
import ch.opum.tricktrack.ui.DialogButtonRow
import ch.opum.tricktrack.ui.DialogCancelButton
import ch.opum.tricktrack.ui.DialogConfirmButton
import ch.opum.tricktrack.ui.clearFocusOnTap

/** Shortest backup password: it protects a file that may sit in a cloud folder for years. */
const val BACKUP_PASSWORD_MIN_LENGTH = 8

/**
 * Asks for a backup password. [confirm] = true: setting a new one (typed twice, with the warning that a forgotten
 * password can't be recovered). false: opening a protected backup, [wrongPassword] shows that the last one didn't fit.
 * The text lives only in this sheet's state; it is not saved across configuration changes on purpose.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupPasswordSheet(
    confirm: Boolean,
    onDone: (CharArray) -> Unit,
    onDismiss: () -> Unit,
    wrongPassword: Boolean = false
) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var triedToSave by remember { mutableStateOf(false) }

    val tooShort = confirm && password.length < BACKUP_PASSWORD_MIN_LENGTH
    val mismatch = confirm && password != repeat
    val canSave = password.isNotEmpty() && !tooShort && !mismatch

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTap()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = stringResource(if (confirm) R.string.backup_password_set_title else R.string.backup_password_enter_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(if (confirm) R.string.backup_password_set_message else R.string.backup_password_enter_message),
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(24.dp))

            PasswordField(
                value = password,
                onValueChange = { password = it },
                label = stringResource(R.string.backup_password_label),
                visible = visible,
                onToggleVisible = { visible = !visible },
                error = when {
                    !confirm && wrongPassword && password.isEmpty() -> stringResource(R.string.backup_password_wrong)
                    triedToSave && tooShort -> stringResource(R.string.backup_password_too_short, BACKUP_PASSWORD_MIN_LENGTH)
                    else -> null
                }
            )
            if (confirm) {
                Spacer(modifier = Modifier.height(8.dp))
                PasswordField(
                    value = repeat,
                    onValueChange = { repeat = it },
                    label = stringResource(R.string.backup_password_repeat_label),
                    visible = visible,
                    onToggleVisible = { visible = !visible },
                    error = if (triedToSave && !tooShort && mismatch) stringResource(R.string.backup_password_mismatch) else null
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
            DialogButtonRow {
                DialogCancelButton(onClick = onDismiss)
                DialogConfirmButton(
                    label = stringResource(if (confirm) R.string.button_save else R.string.settings_restore_button),
                    icon = if (confirm) Icons.Default.Lock else Icons.Default.LockOpen,
                    onClick = {
                        triedToSave = true
                        if (canSave) onDone(password.toCharArray())
                    }
                )
            }
        }
    }
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onToggleVisible: () -> Unit,
    error: String?
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = onToggleVisible) {
                Icon(
                    imageVector = if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                    contentDescription = stringResource(if (visible) R.string.backup_password_hide else R.string.backup_password_show)
                )
            }
        },
        shape = MaterialTheme.shapes.medium,
        colors = TextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
            focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            unfocusedIndicatorColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent
        ),
        modifier = Modifier.fillMaxWidth()
    )
}
