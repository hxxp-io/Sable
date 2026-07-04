package com.hxxp.sable.ui.tracker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hxxp.sable.data.db.entity.TrackerCategory
import com.hxxp.sable.data.db.entity.TrackerOption

/**
 * The daily-tracker logging surface (Tasks 2–4): quick, low-friction tap-logging of today's mood,
 * discharge, sex drive, symptoms, digestion, stool, sexual activity, tests, life events, and physical
 * activity. Grouped under three headers that map to the three trackers. Designed to sit INSIDE the
 * Today screen's scrolling column (it lays out a plain Column — no scroll of its own).
 *
 * Accessibility (UX-UI-GUIDE.md §2): group titles are TalkBack headings; each chip is ≥48dp and a
 * FilterChip announces its label + selected state. All colour comes from theme roles (no raw hex).
 * These are LOGS, never a diagnosis (guardrail #5) — no flag or interpretation is shown here.
 */
@Composable
fun TrackerLog(
    modifier: Modifier = Modifier,
    viewModel: TrackerViewModel = viewModel(factory = TrackerViewModel.Factory),
) {
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    TrackerLogContent(selected = selected, onToggle = viewModel::onToggle, modifier = modifier)
}

// internal (not private) so TrackerLogTest can render it with a plain selection set (no ViewModel).
@Composable
internal fun TrackerLogContent(
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(com.hxxp.sable.R.string.tracker_today_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(com.hxxp.sable.R.string.tracker_today_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        TrackerGroup.entries.forEach { group ->
            TrackerGroupSection(group = group, selected = selected, onToggle = onToggle)
        }
    }
}

@Composable
private fun TrackerGroupSection(
    group: TrackerGroup,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(group.titleRes),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        group.categories.forEach { category ->
            TrackerCategorySection(category = category, selected = selected, onToggle = onToggle)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrackerCategorySection(
    category: TrackerCategory,
    selected: Set<TrackerOption>,
    onToggle: (TrackerOption) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(trackerCategoryTitleRes(category)),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // A TalkBack heading so users can jump between the 11 categories, not just the 3 groups.
            modifier = Modifier.semantics { heading() },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TrackerOption.forCategory(category).forEach { option ->
                val isSelected = option in selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onToggle(option) },
                    label = { Text(stringResource(trackerOptionLabelRes(option))) },
                    leadingIcon = if (isSelected) {
                        { Icon(imageVector = Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    // A shared minimum width gives the buttons a consistent size (short labels no longer
                    // render tiny); long labels still expand freely, so nothing truncates (Task 5).
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .widthIn(min = TRACKER_CHIP_MIN_WIDTH),
                )
            }
        }
    }
}

/**
 * Shared minimum width for the tracker option buttons (Task 5) so the chips read as a consistent,
 * comfortably-tappable set. A MINIMUM (not a fixed width) — long labels expand past it, so nothing is
 * ever truncated. Sits above the 48dp min-height, so a short-label chip is always wider than it is tall.
 */
private val TRACKER_CHIP_MIN_WIDTH = 92.dp
