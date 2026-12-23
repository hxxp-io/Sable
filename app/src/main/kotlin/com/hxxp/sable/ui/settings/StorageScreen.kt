package com.hxxp.sable.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.R

/**
 * Storage — what is kept on this device: the encrypted DB size, logged-record counts, the honest
 * on-device / no-cloud reminder (Part F.7), and the TRUE-DELETE control (Tier-1 #7, §B.4).
 *
 * True delete lives here rather than on About because this is the page that tells the user what
 * exists on the device; erasing it belongs in the same place. It is deliberately effortful — a
 * distinct error-coloured section, then a dialog, then a typed confirmation — because it is
 * irreversible and there is no backup to fall back on unless the user made one.
 */
@Composable
fun StorageScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val wipePhase by viewModel.wipePhase.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Survives configuration change and process death, so a rotation mid-confirmation does not
    // silently drop the user out of a destructive flow (the bug pattern found on the backup dialog).
    var showWipeDialog by rememberSaveable { mutableStateOf(false) }

    SettingsScaffold(titleRes = R.string.storage_title, onBack = onBack) { modifier ->
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.storage_encrypted_db), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(
                            R.string.storage_db_size,
                            Formatter.formatShortFileSize(context, storage.dbSizeBytes),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.storage_records), style = MaterialTheme.typography.titleMedium)
                    StatRow(stringResource(R.string.storage_periods), storage.periodCount.toString())
                    StatRow(stringResource(R.string.storage_flow_logs), storage.flowCount.toString())
                    StatRow(
                        label = stringResource(R.string.storage_avatar),
                        value = if (storage.avatarBytes > 0) {
                            stringResource(
                                R.string.storage_avatar_set,
                                Formatter.formatShortFileSize(context, storage.avatarBytes.toLong()),
                            )
                        } else {
                            stringResource(R.string.storage_avatar_none)
                        },
                    )
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.storage_on_device_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.storage_on_device_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ── Destructive section ──────────────────────────────────────────
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.storage_danger_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(R.string.storage_danger_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (wipePhase == WipePhase.Failed) {
                        Text(
                            text = stringResource(R.string.wipe_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Button(
                        onClick = { showWipeDialog = true },
                        enabled = wipePhase != WipePhase.Working,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) {
                        if (wipePhase == WipePhase.Working) {
                            // The spinner replaces the label, so it must carry one itself -
                            // otherwise TalkBack announces an unlabelled button mid-wipe.
                            val erasing = stringResource(R.string.wipe_working)
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .heightIn(min = 20.dp)
                                    .semantics { contentDescription = erasing },
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onError,
                            )
                        } else {
                            Text(stringResource(R.string.storage_danger_button))
                        }
                    }
                }
            }
        }
    }

    if (showWipeDialog) {
        WipeConfirmationDialog(
            onDismiss = {
                showWipeDialog = false
                viewModel.clearWipeStatus()
            },
            onConfirm = {
                showWipeDialog = false
                viewModel.deleteEverything()
            },
        )
    }
}

/**
 * The typed-confirmation dialog. The user must type the confirmation word exactly before the
 * destructive button enables — a deliberate speed bump on an action with no undo.
 */
@Composable
private fun WipeConfirmationDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val requiredWord = stringResource(R.string.wipe_confirm_word)
    var typed by rememberSaveable { mutableStateOf("") }
    val matches = typed.trim() == requiredWord

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.wipe_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.wipe_dialog_body))
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.wipe_confirm_label, requiredWord)) },
                    keyboardOptions = KeyboardOptions(
                        // No autocorrect or personalised learning on a destructive confirmation, and
                        // capitalisation matches the required word so the user is not fighting the IME.
                        capitalization = KeyboardCapitalization.Characters,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = matches) {
                Text(
                    text = stringResource(R.string.wipe_confirm),
                    color = if (matches) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.wipe_cancel)) }
        },
    )
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
