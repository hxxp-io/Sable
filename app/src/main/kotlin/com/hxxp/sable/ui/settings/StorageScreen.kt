package com.hxxp.sable.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.R

/**
 * Storage info — what's kept on this device: the encrypted DB size, logged-record counts, and the
 * honest on-device / no-cloud reminder (Part F.7). Read-only; export/true-delete controls are Phase 5.
 */
@Composable
fun StorageScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val context = LocalContext.current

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
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
