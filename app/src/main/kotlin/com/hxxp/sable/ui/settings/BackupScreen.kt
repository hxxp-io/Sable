package com.hxxp.sable.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.R
import java.time.LocalDate

/** Minimum backup passphrase length. Short enough to be usable, long enough to matter with 600k-iter KDF. */
private const val MIN_PASSPHRASE = 8

/**
 * Backup & restore (Phase 5.3 / CLAUDE.md §B.4-B.5). Sable never uploads anything; instead the user
 * exports a SINGLE passphrase-encrypted file to a location THEY choose (SAF — no storage permission)
 * and imports it on the new device. The whole file is AES-256-GCM sealed under the passphrase, so the
 * data is portable yet unreadable to anyone without it — including whatever cloud the user parks it in.
 *
 * Restore REPLACES all current data (atomically); both the copy here and the dialog make that explicit.
 */
@Composable
fun BackupScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val phase by viewModel.backupPhase.collectAsStateWithLifecycle()

    // The user picks the destination/source first, then enters the passphrase in a dialog.
    // Saveable so the pending destination survives recreation too - otherwise the passphrase dialog
    // could come back with nowhere to write.
    var pendingExportUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingImportUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val suggestedName = remember { "sable-backup-${LocalDate.now()}.sable" }

    val createDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> if (uri != null) pendingExportUri = uri }

    val openDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) pendingImportUri = uri }

    SettingsScaffold(titleRes = R.string.backup_title, onBack = onBack) { modifier ->
        Column(
            modifier = modifier
                // enableEdgeToEdge() sets decorFitsSystemWindows=false, so the platform no longer
                // resizes the window for the keyboard - and targetSdk 36 (Android 16) removes the
                // opt-out, so this must be handled in Compose. Scaffold's default contentWindowInsets
                // is systemBars, NOT ime, so without this the soft keyboard covers the field being
                // typed into.
                //
                // ORDER: imePadding comes BEFORE verticalScroll so it shrinks the scroll VIEWPORT.
                // Applied after (i.e. inside the scroll container) it would merely pad the content,
                // leaving the viewport extending under the keyboard - so Compose's focus-driven
                // auto-scroll could still bring a field "into view" at a position the keyboard covers.
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            InfoCard(
                titleRes = R.string.backup_intro_title,
                bodyRes = R.string.backup_intro_body,
            )

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.backup_export_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.backup_export_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { createDoc.launch(suggestedName) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = phase != BackupPhase.Working,
                    ) { Text(stringResource(R.string.backup_export_action)) }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.backup_import_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.backup_import_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { openDoc.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = phase != BackupPhase.Working,
                    ) { Text(stringResource(R.string.backup_import_action)) }
                }
            }

            Text(
                text = stringResource(R.string.backup_passphrase_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // ── Passphrase collection dialogs ─────────────────────────────────────────
    pendingExportUri?.let { uri ->
        ExportPassphraseDialog(
            onConfirm = { pass -> pendingExportUri = null; viewModel.exportTo(uri, pass) },
            onDismiss = { pendingExportUri = null },
        )
    }
    pendingImportUri?.let { uri ->
        ImportPassphraseDialog(
            onConfirm = { pass -> pendingImportUri = null; viewModel.importFrom(uri, pass) },
            onDismiss = { pendingImportUri = null },
        )
    }

    // ── Status (progress / result / error) ────────────────────────────────────
    when (val p = phase) {
        BackupPhase.Working -> WorkingDialog()
        BackupPhase.ExportDone -> ResultDialog(
            titleRes = R.string.backup_export_done_title,
            message = stringResource(R.string.backup_export_done_body),
            onDismiss = viewModel::clearBackupStatus,
        )
        is BackupPhase.ImportDone -> ResultDialog(
            titleRes = R.string.backup_import_done_title,
            message = pluralStringResource(R.plurals.backup_import_done_body, p.recordCount, p.recordCount),
            onDismiss = viewModel::clearBackupStatus,
        )
        is BackupPhase.Failed -> ResultDialog(
            titleRes = R.string.backup_error_title,
            message = stringResource(p.error.messageRes()),
            onDismiss = viewModel::clearBackupStatus,
        )
        BackupPhase.Idle -> Unit
    }
}

private fun BackupError.messageRes(): Int = when (this) {
    BackupError.WRONG_PASSPHRASE -> R.string.backup_error_wrong_passphrase
    BackupError.INCOMPATIBLE_VERSION -> R.string.backup_error_incompatible
    BackupError.MALFORMED -> R.string.backup_error_malformed
    BackupError.IO -> R.string.backup_error_io
    BackupError.UNKNOWN -> R.string.backup_error_unknown
}

@Composable
private fun InfoCard(titleRes: Int, bodyRes: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ExportPassphraseDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    // rememberSaveable, not remember: a rotation (or a system-initiated recreation while the user is
    // in their password manager) previously dropped the dialog's state silently, aborting the flow -
    // and on export that could leave a 0-byte file at the chosen destination that looks like a backup.
    var passphrase by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var reveal by rememberSaveable { mutableStateOf(false) }

    val tooShort = passphrase.length < MIN_PASSPHRASE
    val mismatch = confirm.isNotEmpty() && passphrase != confirm
    val valid = !tooShort && passphrase == confirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_set_passphrase_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.backup_set_passphrase_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                PassphraseField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    labelRes = R.string.backup_passphrase_label,
                    reveal = reveal,
                    onToggleReveal = { reveal = !reveal },
                    isError = passphrase.isNotEmpty() && tooShort,
                    supportingRes = R.string.backup_passphrase_hint,
                )
                PassphraseField(
                    value = confirm,
                    onValueChange = { confirm = it },
                    labelRes = R.string.backup_passphrase_confirm_label,
                    reveal = reveal,
                    onToggleReveal = { reveal = !reveal },
                    isError = mismatch,
                    supportingRes = if (mismatch) R.string.backup_passphrase_mismatch else null,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(passphrase) }, enabled = valid) {
                Text(stringResource(R.string.backup_export_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ImportPassphraseDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var passphrase by rememberSaveable { mutableStateOf("") }
    var reveal by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.backup_restore_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                PassphraseField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    labelRes = R.string.backup_passphrase_label,
                    reveal = reveal,
                    onToggleReveal = { reveal = !reveal },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(passphrase) }, enabled = passphrase.isNotEmpty()) {
                Text(stringResource(R.string.backup_restore_confirm_action))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PassphraseField(
    value: String,
    onValueChange: (String) -> Unit,
    labelRes: Int,
    reveal: Boolean,
    onToggleReveal: () -> Unit,
    isError: Boolean = false,
    supportingRes: Int? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(labelRes)) },
        singleLine = true,
        isError = isError,
        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            TextButton(onClick = onToggleReveal) {
                Text(stringResource(if (reveal) R.string.backup_hide else R.string.backup_show))
            }
        },
        supportingText = supportingRes?.let { { Text(stringResource(it)) } },
    )
}

@Composable
private fun WorkingDialog() {
    AlertDialog(
        onDismissRequest = {}, // non-cancellable while crypto/DB work is in flight
        title = { Text(stringResource(R.string.backup_working_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(Modifier.size(36.dp))
                Text(stringResource(R.string.backup_working_body), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun ResultDialog(titleRes: Int, message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}
