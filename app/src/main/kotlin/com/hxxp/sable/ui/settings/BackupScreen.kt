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
    BackupContent(
        phase = phase,
        onExportPassphrase = viewModel::beginExport,
        onExportDestination = viewModel::onExportDestination,
        onImport = { uri, pass -> viewModel.importFrom(uri, pass) },
        onClearStatus = viewModel::clearBackupStatus,
        onBack = onBack,
    )
}

/** The page itself, free of the ViewModel so its flow can be tested with a fake file picker. */
@Composable
internal fun BackupContent(
    phase: BackupPhase,
    onExportPassphrase: (String) -> Unit,
    onExportDestination: (Uri?) -> Unit,
    onImport: (Uri, String) -> Unit,
    onClearStatus: () -> Unit,
    onBack: () -> Unit,
) {
    // EXPORT asks for the passphrase first and the destination last, because the system picker creates
    // the file as soon as the user taps Save. The other order left an empty file that looked like a
    // backup whenever someone cancelled at the passphrase.
    var askExportPassphrase by rememberSaveable { mutableStateOf(false) }

    // IMPORT picks the file first; opening an existing file creates nothing. Saveable so the choice
    // survives recreation - otherwise the passphrase dialog could come back with nothing to read.
    var pendingImportUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val suggestedName = remember { "sable-backup-${LocalDate.now()}.sable" }

    val createDoc = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> onExportDestination(uri) }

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
                        onClick = { askExportPassphrase = true },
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
    if (askExportPassphrase) {
        ExportPassphraseDialog(
            onConfirm = { pass ->
                // Guarded: a second tap landing before the dialog closes must not open a second picker.
                if (askExportPassphrase) {
                    askExportPassphrase = false
                    onExportPassphrase(pass)
                    createDoc.launch(suggestedName)
                }
            },
            onDismiss = { askExportPassphrase = false },
        )
    }
    pendingImportUri?.let { uri ->
        ImportPassphraseDialog(
            onConfirm = { pass -> pendingImportUri = null; onImport(uri, pass) },
            onDismiss = { pendingImportUri = null },
        )
    }

    // ── Status (progress / result / error) ────────────────────────────────────
    when (val p = phase) {
        BackupPhase.Working -> WorkingDialog()
        BackupPhase.ExportDone -> ResultDialog(
            titleRes = R.string.backup_export_done_title,
            message = stringResource(R.string.backup_export_done_body),
            onDismiss = onClearStatus,
        )
        is BackupPhase.ImportDone -> ResultDialog(
            titleRes = R.string.backup_import_done_title,
            message = pluralStringResource(R.plurals.backup_import_done_body, p.recordCount, p.recordCount),
            onDismiss = onClearStatus,
        )
        is BackupPhase.Failed -> ResultDialog(
            titleRes = R.string.backup_error_title,
            message = stringResource(p.error.messageRes()),
            onDismiss = onClearStatus,
        )
        BackupPhase.Idle -> Unit
    }
}

private fun BackupError.messageRes(): Int = when (this) {
    BackupError.WRONG_PASSPHRASE -> R.string.backup_error_wrong_passphrase
    BackupError.INCOMPATIBLE_VERSION -> R.string.backup_error_incompatible
    BackupError.MALFORMED -> R.string.backup_error_malformed
    BackupError.IO -> R.string.backup_error_io
    BackupError.EXPORT_INTERRUPTED -> R.string.backup_error_export_interrupted
    BackupError.EXPORT_FAILED -> R.string.backup_error_export_failed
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
    // in their password manager) previously dropped the dialog's state silently, aborting the flow.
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
