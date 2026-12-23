package com.hxxp.sable.ui.health

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.SleepSessionEntity
import com.hxxp.sable.data.health.HcAvailability
import com.hxxp.sable.data.health.HealthConnectPermissions
import com.hxxp.sable.ui.settings.SettingsScaffold
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Play Store package name of the Health Connect provider. */
private const val HC_PACKAGE = "com.google.android.apps.healthdata"

/**
 * The Health Connect control page (Settings → Health Connect, Tasks 6/7). The single place a user opts
 * in, grants the OS permissions, triggers a FOREGROUND sync, views recent sleep, and opts out (purge).
 * Everything is off by default; the copy is honest about read-only / on-device / foreground-only.
 */
@Composable
fun HealthConnectScreen(
    onBack: () -> Unit,
    viewModel: HealthViewModel = viewModel(factory = HealthViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var lastMessage by remember { mutableStateOf<HealthMessage?>(null) }
    var showPurgeConfirm by remember { mutableStateOf(false) }

    // OS permission request; re-check grants when the system dialog returns.
    val permissionLauncher = rememberLauncherForActivityResult(HealthConnectPermissions.requestContract()) {
        viewModel.refreshAvailability()
    }

    androidx.compose.runtime.LaunchedEffect(viewModel) {
        viewModel.messages.collect { lastMessage = it }
    }

    SettingsScaffold(titleRes = R.string.hc_title, onBack = onBack) { modifier ->
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            InfoCard(R.string.hc_intro_title, R.string.hc_intro_body)

            ToggleCard(enabled = state.enabled, onToggle = viewModel::setEnabled)

            if (state.enabled) {
                when (state.availability) {
                    HcAvailability.UNAVAILABLE -> StatusCard(stringResource(R.string.hc_status_unavailable))
                    HcAvailability.PROVIDER_UPDATE_REQUIRED -> Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.hc_status_update_required), style = MaterialTheme.typography.bodyMedium)
                            Button(onClick = { openHealthConnectInStore(context) }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.hc_get_provider))
                            }
                        }
                    }
                    HcAvailability.AVAILABLE -> AvailableSection(
                        state = state,
                        lastMessage = lastMessage,
                        onGrant = { permissionLauncher.launch(HealthConnectPermissions.READ) },
                        onSync = viewModel::sync,
                        onPurge = { showPurgeConfirm = true },
                    )
                }
            }

            DataTypesCard()
        }
    }

    if (showPurgeConfirm) {
        AlertDialog(
            onDismissRequest = { showPurgeConfirm = false },
            title = { Text(stringResource(R.string.hc_purge_confirm_title)) },
            text = { Text(stringResource(R.string.hc_purge_confirm_body)) },
            confirmButton = {
                TextButton(onClick = { viewModel.purge(); showPurgeConfirm = false }) {
                    Text(stringResource(R.string.hc_purge_confirm_action))
                }
            },
            dismissButton = { TextButton(onClick = { showPurgeConfirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun AvailableSection(
    state: HealthUiState,
    lastMessage: HealthMessage?,
    onGrant: () -> Unit,
    onSync: () -> Unit,
    onPurge: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val statusRes = when {
                state.fullyGranted -> R.string.hc_permission_granted
                state.grantedTypes.isNotEmpty() -> R.string.hc_permission_partial
                else -> R.string.hc_permission_none
            }
            Text(stringResource(statusRes), style = MaterialTheme.typography.bodyMedium)

            if (!state.fullyGranted) {
                Button(onClick = onGrant, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.hc_grant))
                }
            }

            Button(
                onClick = onSync,
                enabled = state.canSync && !state.syncing,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(if (state.syncing) R.string.hc_syncing else R.string.hc_sync_now))
            }

            SyncResultText(lastMessage)
        }
    }

    SleepCard(state.recentSleep)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = onPurge, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.hc_purge))
        }
        Text(
            stringResource(R.string.hc_purge_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SyncResultText(message: HealthMessage?) {
    val text = when (message) {
        is HealthMessage.Synced -> if (message.bbt == 0 && message.sleep == 0) {
            stringResource(R.string.hc_sync_none)
        } else {
            listOfNotNull(
                if (message.bbt > 0) pluralStringResource(R.plurals.hc_sync_bbt_result, message.bbt, message.bbt) else null,
                if (message.sleep > 0) pluralStringResource(R.plurals.hc_sync_sleep_result, message.sleep, message.sleep) else null,
            ).joinToString(" ")
        }
        is HealthMessage.Purged -> stringResource(R.string.hc_purge_done)
        null -> null
    }
    if (text != null) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SleepCard(sessions: List<SleepSessionEntity>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.hc_sleep_recent_title), style = MaterialTheme.typography.titleMedium)
            if (sessions.isEmpty()) {
                Text(
                    stringResource(R.string.hc_sleep_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                sessions.forEach { s ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(formatSessionDate(s.startAt), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        val h = s.durationSeconds / 3600
                        val m = (s.durationSeconds % 3600) / 60
                        Text(
                            stringResource(R.string.hc_sleep_duration, h, m),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DataTypesCard() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.hc_data_types_title), style = MaterialTheme.typography.titleMedium)
            Text("• " + stringResource(R.string.hc_data_type_bbt), style = MaterialTheme.typography.bodyMedium)
            Text("• " + stringResource(R.string.hc_data_type_sleep), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.hc_privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ToggleCard(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        // The whole row is the control (toggleable merges the labels into the switch's semantics,
        // so TalkBack reads "Health Connect, on, switch" instead of a bare "Off, switch"), and it
        // gives a far larger target than the switch thumb alone.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = enabled, onValueChange = onToggle, role = Role.Switch)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.hc_toggle_label), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.hc_toggle_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // null: the Row owns the click, so the switch must not be separately focusable.
            Switch(checked = enabled, onCheckedChange = null)
        }
    }
}

@Composable
private fun InfoCard(titleRes: Int, bodyRes: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(bodyRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusCard(text: String) {
    Card(Modifier.fillMaxWidth()) {
        Text(text, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Launch the Play Store at the Health Connect provider (falls back to the web listing). User-initiated. */
private fun openHealthConnectInStore(context: android.content.Context) {
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$HC_PACKAGE"))
    try {
        context.startActivity(market)
    } catch (e: ActivityNotFoundException) {
        try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$HC_PACKAGE")),
            )
        } catch (e2: ActivityNotFoundException) {
            // No Play Store and no browser — nothing we can open; fail silently rather than crash.
        }
    }
}

private val sessionDateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private fun formatSessionDate(startEpochSecond: Long): String =
    Instant.ofEpochSecond(startEpochSecond).atZone(ZoneId.systemDefault()).toLocalDate().format(sessionDateFormatter)
