package com.hxxp.sable.ui.recovery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R

/**
 * Shown when the encrypted database exists but its key material cannot be recovered
 * (`DatabaseKeyUnrecoverableException` — the Part F.2 key-loss vector).
 *
 * WHY THIS SCREEN EXISTS: [com.hxxp.sable.data.crypto.DatabaseKeyManager] deliberately FAILS SAFE
 * rather than re-keying over user data, and its KDoc promises the app will "offer an honest recovery
 * path". Until now nothing caught that exception, so the promise resolved to an unhandled crash on
 * every launch — a crash-loop with no way out except clearing app data, which is the very data loss
 * the fail-safe was protecting against.
 *
 * WHAT WE CAN HONESTLY OFFER: nothing can decrypt the existing database — the key is genuinely gone,
 * and that is by design (a non-exportable Keystore key is what makes the privacy guarantee real). So
 * the screen does not pretend recovery is possible. It explains what happened in plain words, and
 * offers the only real way forward: erase the unreadable database and start again, after which an
 * encrypted backup can be restored from Settings if the user has one.
 */
@Composable
fun DatabaseRecoveryScreen(onEraseAndRestart: () -> Unit, erasing: Boolean) {
    var showConfirm by rememberSaveable { mutableStateOf(false) }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(R.string.recovery_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                text = stringResource(R.string.recovery_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.recovery_backup_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { showConfirm = true },
                enabled = !erasing,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(
                    stringResource(
                        if (erasing) R.string.recovery_erasing else R.string.recovery_erase_button,
                    ),
                )
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(stringResource(R.string.recovery_confirm_title)) },
            text = { Text(stringResource(R.string.recovery_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirm = false
                        onEraseAndRestart()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.recovery_erase_button),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text(stringResource(R.string.wipe_cancel))
                }
            },
        )
    }
}
