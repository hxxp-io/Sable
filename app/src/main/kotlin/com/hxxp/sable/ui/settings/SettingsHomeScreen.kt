package com.hxxp.sable.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hxxp.sable.R

/**
 * Settings entry list (top-app-bar gear opens here, UX-UI-GUIDE.md §1). Each row is ≤2 taps to its
 * page. Back on this screen exits Settings (handled by [SettingsSection]).
 */
@Composable
fun SettingsHomeScreen(onOpen: (SettingsRoute) -> Unit, onExit: () -> Unit) {
    SettingsScaffold(titleRes = R.string.settings_title, onBack = onExit) { modifier ->
        Column(modifier.verticalScroll(rememberScrollState())) {
            SettingsEntryRow(
                icon = Icons.Filled.Person,
                titleRes = R.string.settings_entry_profile,
                summaryRes = R.string.settings_entry_profile_summary,
                onClick = { onOpen(SettingsRoute.PROFILE) },
            )
            SettingsEntryRow(
                icon = Icons.Filled.Medication,
                titleRes = R.string.settings_entry_birth_control,
                summaryRes = R.string.settings_entry_birth_control_summary,
                onClick = { onOpen(SettingsRoute.BIRTH_CONTROL) },
            )
            SettingsEntryRow(
                icon = Icons.Filled.Palette,
                titleRes = R.string.settings_entry_appearance,
                summaryRes = R.string.settings_entry_appearance_summary,
                onClick = { onOpen(SettingsRoute.APPEARANCE) },
            )
            SettingsEntryRow(
                icon = Icons.Filled.MonitorHeart,
                titleRes = R.string.settings_entry_health_connect,
                summaryRes = R.string.settings_entry_health_connect_summary,
                onClick = { onOpen(SettingsRoute.HEALTH_CONNECT) },
            )
            SettingsEntryRow(
                icon = Icons.Filled.Storage,
                titleRes = R.string.settings_entry_storage,
                summaryRes = R.string.settings_entry_storage_summary,
                onClick = { onOpen(SettingsRoute.STORAGE) },
            )
            SettingsEntryRow(
                icon = Icons.Filled.Lock,
                titleRes = R.string.settings_entry_backup,
                summaryRes = R.string.settings_entry_backup_summary,
                onClick = { onOpen(SettingsRoute.BACKUP) },
            )
            // Play's User Data policy expects the policy to be readily reachable, so it gets a
            // top-level row of its own as well as a link from About.
            SettingsEntryRow(
                icon = Icons.Filled.PrivacyTip,
                titleRes = R.string.settings_entry_privacy,
                summaryRes = R.string.settings_entry_privacy_summary,
                onClick = { onOpen(SettingsRoute.PRIVACY_POLICY) },
            )
            SettingsEntryRow(
                icon = Icons.Filled.Info,
                titleRes = R.string.settings_entry_about,
                summaryRes = R.string.settings_entry_about_summary,
                onClick = { onOpen(SettingsRoute.ABOUT) },
            )
        }
    }
}

@Composable
private fun SettingsEntryRow(icon: ImageVector, titleRes: Int, summaryRes: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(summaryRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
