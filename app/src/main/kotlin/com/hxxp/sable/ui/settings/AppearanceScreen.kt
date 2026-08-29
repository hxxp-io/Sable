package com.hxxp.sable.ui.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hxxp.sable.R
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.ui.theme.SableThemeCatalog
import com.hxxp.sable.ui.theme.SableThemeSpec
import com.hxxp.sable.ui.theme.ThemeCategory

/**
 * Appearance (S.5): the 9-theme picker + light/dark/system + Material You. Selecting persists instantly
 * to the encrypted store; because [com.hxxp.sable.ui.MainActivity] observes that store, the whole app
 * (this screen included) re-themes live. Every swatch/chip is ≥48dp with a spoken description; all
 * colour comes from theme roles (the swatch preview colours come from each theme's OWN scheme).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    val darkResolved = when (appearance.darkMode) {
        DarkModePref.SYSTEM -> isSystemInDarkTheme()
        DarkModePref.LIGHT -> false
        DarkModePref.DARK -> true
    }
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    SettingsScaffold(titleRes = R.string.appearance_title, onBack = onBack) { modifier ->
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // ── Light & dark ──
            SectionHeader(stringResource(R.string.appearance_mode_section))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip(R.string.appearance_mode_system, appearance.darkMode == DarkModePref.SYSTEM) {
                    viewModel.setDarkMode(DarkModePref.SYSTEM)
                }
                ModeChip(R.string.appearance_mode_light, appearance.darkMode == DarkModePref.LIGHT) {
                    viewModel.setDarkMode(DarkModePref.LIGHT)
                }
                ModeChip(R.string.appearance_mode_dark, appearance.darkMode == DarkModePref.DARK) {
                    viewModel.setDarkMode(DarkModePref.DARK)
                }
            }

            // ── Theme picker (grouped by category) ──
            SectionHeader(stringResource(R.string.appearance_theme_section))
            val grouped = SableThemeCatalog.themes.groupBy { it.category }
            ThemeCategory.entries.forEach { category ->
                val themes = grouped[category].orEmpty()
                if (themes.isNotEmpty()) {
                    Text(
                        text = stringResource(category.displayNameRes),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        themes.forEach { spec ->
                            ThemeSwatch(
                                spec = spec,
                                dark = darkResolved,
                                selected = spec.id == appearance.themeId && !appearance.dynamicColor,
                                onClick = { viewModel.setThemeId(spec.id) },
                            )
                        }
                    }
                }
            }

            // ── Material You ──
            SectionHeader(stringResource(R.string.appearance_dynamic))
            // Whole-row toggleable so TalkBack announces the summary WITH the switch state and role,
            // rather than an unlabelled "Off, switch".
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = appearance.dynamicColor && dynamicAvailable,
                        onValueChange = { viewModel.setDynamicColor(it) },
                        enabled = dynamicAvailable,
                        role = Role.Switch,
                    ),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (dynamicAvailable) R.string.appearance_dynamic_summary else R.string.appearance_dynamic_unavailable,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = appearance.dynamicColor && dynamicAvailable,
                    onCheckedChange = null,
                    enabled = dynamicAvailable,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun ModeChip(labelRes: Int, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(labelRes)) },
        leadingIcon = if (selected) {
            { Icon(Icons.Filled.Check, contentDescription = null) }
        } else {
            null
        },
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

@Composable
private fun ThemeSwatch(spec: SableThemeSpec, dark: Boolean, selected: Boolean, onClick: () -> Unit) {
    val scheme = if (dark) spec.darkScheme else spec.lightScheme
    val name = stringResource(spec.displayNameRes)
    val description = stringResource(R.string.appearance_theme_a11y, name)
    val select = onClick
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            // One clean spoken label, but RE-DECLARE the action + Button role + selected state that
            // clearAndSetSemantics would otherwise drop (so TalkBack can announce & activate the swatch).
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                this.selected = selected
                onClick { select(); true }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.surface)
                .border(if (selected) 2.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                ColorDot(scheme.primary)
                ColorDot(scheme.secondary)
                ColorDot(scheme.tertiary)
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Spacer(Modifier.heightIn(min = 4.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ColorDot(color: Color) {
    Box(Modifier.size(20.dp).clip(CircleShape).background(color))
}
